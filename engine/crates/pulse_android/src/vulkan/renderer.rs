//! Archivo: engine/crates/pulse_android/src/vulkan/renderer.rs
//! Propósito: Renderizador 2D real sobre Vulkan 1.1 (`ash` 0.38) para Android (`armeabi-v7a` y `arm64-v8a`).
//! Gestiona `VkInstance`, `VkDevice`, `VkSwapchainKHR` (sobre `ANativeWindow` obtenido dinámicamente de
//! `libandroid.so`), pipeline gráfico con mezcla alfa premultiplicada, carga/evicción de texturas RGBA8,
//! descriptores y envío por lotes (1 llamada JNI por frame) con paridad 1:1 respecto al pipeline OpenGL ES.

use super::probe::probe_vulkan_11;
use super::spirv::{build_quad_fragment_spirv, build_quad_vertex_spirv};
use ash::{Device, Entry, Instance, vk};
use jni::JNIEnv;
use jni::objects::JObject;
use parking_lot::Mutex;
use pulse_core::gfx_backend::MIN_VULKAN_API_VERSION;
use std::collections::HashMap;
use std::ffi::c_void;
use std::sync::OnceLock;
use std::sync::atomic::{AtomicI64, Ordering};

const MAX_FRAMES_IN_FLIGHT: usize = 2;
const INITIAL_QUAD_CAPACITY: usize = 4096;
const FLOATS_PER_VERTEX: usize = 8;
const VERTICES_PER_QUAD: usize = 4;
const INDICES_PER_QUAD: usize = 6;
const DESCRIPTORS_PER_POOL: u32 = 256;

#[repr(C)]
#[derive(Clone, Copy)]
pub struct BatchDrawCmd {
    pub tex_id: i32,
    pub first_quad: i32,
    pub quad_count: i32,
}

type FnFromSurface =
    unsafe extern "C" fn(env: *mut jni::sys::JNIEnv, surface: jni::sys::jobject) -> *mut c_void;
type FnReleaseWindow = unsafe extern "C" fn(window: *mut c_void);

struct AndroidWindowFns {
    _lib_handle: *mut c_void,
    from_surface: FnFromSurface,
    release_window: FnReleaseWindow,
}

// SAFETY: Punteros de funciones C globales cargados una vez desde `libandroid.so` (inmutables).
unsafe impl Send for AndroidWindowFns {}
unsafe impl Sync for AndroidWindowFns {}

static ANDROID_WINDOW_FNS: OnceLock<Option<AndroidWindowFns>> = OnceLock::new();

fn android_window_fns() -> Option<&'static AndroidWindowFns> {
    ANDROID_WINDOW_FNS
        .get_or_init(|| unsafe {
            let handle = libc::dlopen(c"libandroid.so".as_ptr(), libc::RTLD_LAZY);
            if handle.is_null() {
                return None;
            }
            let sym_from = libc::dlsym(handle, c"ANativeWindow_fromSurface".as_ptr());
            let sym_rel = libc::dlsym(handle, c"ANativeWindow_release".as_ptr());
            if sym_from.is_null() || sym_rel.is_null() {
                libc::dlclose(handle);
                return None;
            }
            Some(AndroidWindowFns {
                _lib_handle: handle,
                from_surface: std::mem::transmute::<*mut c_void, FnFromSurface>(sym_from),
                release_window: std::mem::transmute::<*mut c_void, FnReleaseWindow>(sym_rel),
            })
        })
        .as_ref()
}

struct FrameSync {
    image_available: vk::Semaphore,
    in_flight: vk::Fence,
    cmd_buf: vk::CommandBuffer,
    vertex_buf: vk::Buffer,
    vertex_mem: vk::DeviceMemory,
    vertex_mapped: *mut f32,
    vertex_quad_capacity: usize,
}

// SAFETY: Acceso serializado mediante el `Mutex<VulkanRenderer>` por instancia de superficie.
unsafe impl Send for FrameSync {}

struct VulkanTexture {
    image: vk::Image,
    memory: vk::DeviceMemory,
    view: vk::ImageView,
    sampler: vk::Sampler,
    descriptor_set: vk::DescriptorSet,
    pool_index: usize,
    linear_filter: bool,
}

struct SwapchainResources {
    swapchain: vk::SwapchainKHR,
    extent: vk::Extent2D,
    views: Vec<vk::ImageView>,
    framebuffers: Vec<vk::Framebuffer>,
    render_finished: Vec<vk::Semaphore>,
}

pub struct VulkanRenderer {
    _entry: Entry,
    instance: Instance,
    surface_loader: ash::khr::surface::Instance,
    android_surface_loader: ash::khr::android_surface::Instance,
    phys_device: vk::PhysicalDevice,
    mem_props: vk::PhysicalDeviceMemoryProperties,
    queue_family_index: u32,
    device: Device,
    queue: vk::Queue,
    swapchain_loader: ash::khr::swapchain::Device,

    render_pass_format: vk::Format,
    render_pass: vk::RenderPass,
    descriptor_set_layout: vk::DescriptorSetLayout,
    pipeline_layout: vk::PipelineLayout,
    pipeline: vk::Pipeline,

    cmd_pool: vk::CommandPool,
    transfer_cmd_buf: vk::CommandBuffer,
    transfer_fence: vk::Fence,

    frames: Vec<FrameSync>,
    current_frame: usize,

    index_buf: vk::Buffer,
    index_mem: vk::DeviceMemory,
    index_quad_capacity: usize,

    descriptor_pools: Vec<(vk::DescriptorPool, u32)>,
    textures: HashMap<i32, VulkanTexture>,

    native_window: *mut c_void,
    surface: vk::SurfaceKHR,
    swapchain: Option<SwapchainResources>,
    requested_width: u32,
    requested_height: u32,
    swapchain_dirty: bool,

    pub device_label: String,
    pub max_texture_size: u32,
    pub last_error: String,
}

// SAFETY: Toda mutación y llamada Vulkan pasa bajo el mutex por renderer en el hilo de renderizado.
unsafe impl Send for VulkanRenderer {}

static NEXT_RENDERER_HANDLE: AtomicI64 = AtomicI64::new(1);
static RENDERERS: OnceLock<Mutex<HashMap<i64, VulkanRenderer>>> = OnceLock::new();

fn renderer_registry() -> &'static Mutex<HashMap<i64, VulkanRenderer>> {
    RENDERERS.get_or_init(|| Mutex::new(HashMap::new()))
}

pub fn create_vulkan_renderer() -> Result<(i64, String, u32), String> {
    let renderer = VulkanRenderer::new()?;
    let label = renderer.device_label.clone();
    let max_tex = renderer.max_texture_size;
    let handle = NEXT_RENDERER_HANDLE.fetch_add(1, Ordering::Relaxed);
    renderer_registry().lock().insert(handle, renderer);
    Ok((handle, label, max_tex))
}

pub fn attach_vulkan_surface(
    handle: i64,
    env: &mut JNIEnv,
    surface_obj: &JObject,
    width: u32,
    height: u32,
) -> Result<(), String> {
    let mut reg = renderer_registry().lock();
    let renderer = reg
        .get_mut(&handle)
        .ok_or_else(|| "Handle Vulkan inválido".to_string())?;
    let res = renderer.attach_surface(env, surface_obj, width, height);
    if let Err(ref err) = res {
        renderer.last_error = err.clone();
    } else {
        renderer.last_error.clear();
    }
    res
}

pub fn detach_vulkan_surface(handle: i64) {
    let mut reg = renderer_registry().lock();
    if let Some(renderer) = reg.get_mut(&handle) {
        renderer.destroy_surface_and_window();
    }
}

pub fn last_vulkan_error(handle: i64) -> String {
    let reg = renderer_registry().lock();
    reg.get(&handle)
        .map(|r| r.last_error.clone())
        .unwrap_or_else(|| "Handle Vulkan inválido".to_string())
}

pub fn resize_vulkan_surface(handle: i64, width: u32, height: u32) -> Result<(), String> {
    let mut reg = renderer_registry().lock();
    let renderer = reg
        .get_mut(&handle)
        .ok_or_else(|| "Handle Vulkan inválido".to_string())?;
    renderer.resize(width, height);
    Ok(())
}

pub fn upload_vulkan_texture_rgba8(
    handle: i64,
    tex_id: i32,
    width: u32,
    height: u32,
    rgba_bytes: &[u8],
    linear_filter: bool,
) -> Result<(), String> {
    let mut reg = renderer_registry().lock();
    let renderer = reg
        .get_mut(&handle)
        .ok_or_else(|| "Handle Vulkan inválido".to_string())?;
    renderer.upload_texture_rgba8(tex_id, width, height, rgba_bytes, linear_filter)
}

pub fn update_vulkan_texture_filter(
    handle: i64,
    tex_id: i32,
    linear_filter: bool,
) -> Result<(), String> {
    let mut reg = renderer_registry().lock();
    let renderer = reg
        .get_mut(&handle)
        .ok_or_else(|| "Handle Vulkan inválido".to_string())?;
    renderer.update_texture_filter(tex_id, linear_filter)
}

pub fn delete_vulkan_texture(handle: i64, tex_id: i32) {
    let mut reg = renderer_registry().lock();
    if let Some(renderer) = reg.get_mut(&handle) {
        renderer.delete_texture(tex_id);
    }
}

pub fn render_vulkan_frame(
    handle: i64,
    clear_rgba: [f32; 4],
    view_w: f32,
    view_h: f32,
    vertices: &[f32],
    batches: &[BatchDrawCmd],
) -> i32 {
    let mut reg = renderer_registry().lock();
    let Some(renderer) = reg.get_mut(&handle) else {
        return -1;
    };
    renderer.render_frame(clear_rgba, view_w, view_h, vertices, batches)
}

pub fn destroy_vulkan_renderer(handle: i64) {
    if let Some(renderer) = renderer_registry().lock().remove(&handle) {
        drop(renderer);
    }
}

impl VulkanRenderer {
    fn new() -> Result<Self, String> {
        let probe = probe_vulkan_11();
        if !probe.supported {
            return Err(probe.reason);
        }

        let entry = unsafe { Entry::load() }
            .map_err(|e| format!("No se pudo cargar libvulkan.so: {e}"))?;

        let app_info = vk::ApplicationInfo::default()
            .application_name(c"FunkyAnvilMobile")
            .application_version(1)
            .engine_name(c"PulseVulkan11")
            .engine_version(1)
            .api_version(MIN_VULKAN_API_VERSION);

        let inst_exts = [
            c"VK_KHR_surface".as_ptr(),
            c"VK_KHR_android_surface".as_ptr(),
        ];
        let inst_info = vk::InstanceCreateInfo::default()
            .application_info(&app_info)
            .enabled_extension_names(&inst_exts);

        let instance = unsafe { entry.create_instance(&inst_info, None) }
            .map_err(|e| format!("vkCreateInstance falló: {e:?}"))?;

        let surface_loader = ash::khr::surface::Instance::new(&entry, &instance);
        let android_surface_loader = ash::khr::android_surface::Instance::new(&entry, &instance);

        let mut chosen: Option<(vk::PhysicalDevice, u32, String, u32)> = None;
        let phys_devices = unsafe { instance.enumerate_physical_devices() }
            .map_err(|e| format!("vkEnumeratePhysicalDevices falló: {e:?}"))?;

        for pdev in phys_devices {
            let props = unsafe { instance.get_physical_device_properties(pdev) };
            let major = vk::api_version_major(props.api_version);
            let minor = vk::api_version_minor(props.api_version);
            if major < 1 || (major == 1 && minor < 1) {
                continue;
            }
            let queues = unsafe { instance.get_physical_device_queue_family_properties(pdev) };
            let Some((q_idx, _)) = queues
                .iter()
                .enumerate()
                .find(|(_, q)| q.queue_count > 0 && q.queue_flags.contains(vk::QueueFlags::GRAPHICS))
            else {
                continue;
            };
            let has_swapchain = unsafe { instance.enumerate_device_extension_properties(pdev) }
                .map(|exts| {
                    exts.iter().any(|ext| {
                        let name = unsafe { std::ffi::CStr::from_ptr(ext.extension_name.as_ptr()) };
                        name == c"VK_KHR_swapchain"
                    })
                })
                .unwrap_or(false);
            if !has_swapchain {
                continue;
            }
            let name = unsafe {
                std::ffi::CStr::from_ptr(props.device_name.as_ptr())
                    .to_string_lossy()
                    .into_owned()
            };
            let max_tex = props.limits.max_image_dimension2_d.clamp(2048, 8192);
            let label = format!("Vulkan {major}.{minor} · {name}");
            chosen = Some((pdev, q_idx as u32, label, max_tex));
            break;
        }

        let Some((phys_device, queue_family_index, device_label, max_texture_size)) = chosen else {
            unsafe {
                instance.destroy_instance(None);
            }
            return Err("No se encontró GPU física compatible con Vulkan 1.1+".to_string());
        };

        let mem_props = unsafe { instance.get_physical_device_memory_properties(phys_device) };

        let queue_priorities = [1.0_f32];
        let queue_infos = [vk::DeviceQueueCreateInfo::default()
            .queue_family_index(queue_family_index)
            .queue_priorities(&queue_priorities)];
        let dev_exts = [c"VK_KHR_swapchain".as_ptr()];
        let dev_info = vk::DeviceCreateInfo::default()
            .queue_create_infos(&queue_infos)
            .enabled_extension_names(&dev_exts);

        let device = unsafe { instance.create_device(phys_device, &dev_info, None) }.map_err(|e| {
            unsafe {
                instance.destroy_instance(None);
            }
            format!("vkCreateDevice falló: {e:?}")
        })?;

        let queue = unsafe { device.get_device_queue(queue_family_index, 0) };
        let swapchain_loader = ash::khr::swapchain::Device::new(&instance, &device);

        // RenderPass UNORM (8-bit RGBA lineal/display sin corrección gamma extra)
        let color_format = vk::Format::R8G8B8A8_UNORM;
        let render_pass = Self::create_render_pass(&device, color_format).map_err(|e| {
            unsafe {
                device.destroy_device(None);
                instance.destroy_instance(None);
            }
            e
        })?;

        let binding = vk::DescriptorSetLayoutBinding::default()
            .binding(0)
            .descriptor_type(vk::DescriptorType::COMBINED_IMAGE_SAMPLER)
            .descriptor_count(1)
            .stage_flags(vk::ShaderStageFlags::FRAGMENT);
        let dsl_bindings = [binding];
        let dsl_info = vk::DescriptorSetLayoutCreateInfo::default().bindings(&dsl_bindings);
        let descriptor_set_layout = unsafe { device.create_descriptor_set_layout(&dsl_info, None) }
            .map_err(|e| format!("vkCreateDescriptorSetLayout falló: {e:?}"))?;

        let pc_range = vk::PushConstantRange::default()
            .stage_flags(vk::ShaderStageFlags::VERTEX)
            .offset(0)
            .size(16); // vec4 scaleOffset
        let set_layouts = [descriptor_set_layout];
        let pc_ranges = [pc_range];
        let pl_info = vk::PipelineLayoutCreateInfo::default()
            .set_layouts(&set_layouts)
            .push_constant_ranges(&pc_ranges);
        let pipeline_layout = unsafe { device.create_pipeline_layout(&pl_info, None) }
            .map_err(|e| format!("vkCreatePipelineLayout falló: {e:?}"))?;

        let pipeline =
            Self::create_pipeline(&device, render_pass, pipeline_layout)?;

        let pool_info = vk::CommandPoolCreateInfo::default()
            .flags(vk::CommandPoolCreateFlags::RESET_COMMAND_BUFFER)
            .queue_family_index(queue_family_index);
        let cmd_pool = unsafe { device.create_command_pool(&pool_info, None) }
            .map_err(|e| format!("vkCreateCommandPool falló: {e:?}"))?;

        let alloc_info = vk::CommandBufferAllocateInfo::default()
            .command_pool(cmd_pool)
            .level(vk::CommandBufferLevel::PRIMARY)
            .command_buffer_count((MAX_FRAMES_IN_FLIGHT + 1) as u32);
        let cmd_bufs = unsafe { device.allocate_command_buffers(&alloc_info) }
            .map_err(|e| format!("vkAllocateCommandBuffers falló: {e:?}"))?;

        let transfer_cmd_buf = cmd_bufs[MAX_FRAMES_IN_FLIGHT];
        let fence_signaled =
            vk::FenceCreateInfo::default().flags(vk::FenceCreateFlags::SIGNALED);
        let fence_unsignaled = vk::FenceCreateInfo::default();
        let transfer_fence = unsafe { device.create_fence(&fence_unsignaled, None) }
            .map_err(|e| format!("vkCreateFence(transfer) falló: {e:?}"))?;

        let (index_buf, index_mem) =
            Self::create_static_index_buffer(&device, &mem_props, INITIAL_QUAD_CAPACITY)?;

        let mut frames = Vec::with_capacity(MAX_FRAMES_IN_FLIGHT);
        for i in 0..MAX_FRAMES_IN_FLIGHT {
            let sem_info = vk::SemaphoreCreateInfo::default();
            let image_available = unsafe { device.create_semaphore(&sem_info, None) }
                .map_err(|e| format!("vkCreateSemaphore falló: {e:?}"))?;
            let in_flight = unsafe { device.create_fence(&fence_signaled, None) }
                .map_err(|e| format!("vkCreateFence falló: {e:?}"))?;
            let (vertex_buf, vertex_mem, vertex_mapped) =
                Self::create_vertex_buffer(&device, &mem_props, INITIAL_QUAD_CAPACITY)?;

            frames.push(FrameSync {
                image_available,
                in_flight,
                cmd_buf: cmd_bufs[i],
                vertex_buf,
                vertex_mem,
                vertex_mapped,
                vertex_quad_capacity: INITIAL_QUAD_CAPACITY,
            });
        }

        Ok(Self {
            _entry: entry,
            instance,
            surface_loader,
            android_surface_loader,
            phys_device,
            mem_props,
            queue_family_index,
            device,
            queue,
            swapchain_loader,
            render_pass_format: color_format,
            render_pass,
            descriptor_set_layout,
            pipeline_layout,
            pipeline,
            cmd_pool,
            transfer_cmd_buf,
            transfer_fence,
            frames,
            current_frame: 0,
            index_buf,
            index_mem,
            index_quad_capacity: INITIAL_QUAD_CAPACITY,
            descriptor_pools: Vec::new(),
            textures: HashMap::new(),
            native_window: std::ptr::null_mut(),
            surface: vk::SurfaceKHR::null(),
            swapchain: None,
            requested_width: 1280,
            requested_height: 720,
            swapchain_dirty: false,
            device_label,
            max_texture_size,
            last_error: String::new(),
        })
    }

    fn create_render_pass(device: &Device, format: vk::Format) -> Result<vk::RenderPass, String> {
        let color_att = vk::AttachmentDescription::default()
            .format(format)
            .samples(vk::SampleCountFlags::TYPE_1)
            .load_op(vk::AttachmentLoadOp::CLEAR)
            .store_op(vk::AttachmentStoreOp::STORE)
            .stencil_load_op(vk::AttachmentLoadOp::DONT_CARE)
            .stencil_store_op(vk::AttachmentStoreOp::DONT_CARE)
            .initial_layout(vk::ImageLayout::UNDEFINED)
            .final_layout(vk::ImageLayout::PRESENT_SRC_KHR);
        let color_ref = vk::AttachmentReference::default()
            .attachment(0)
            .layout(vk::ImageLayout::COLOR_ATTACHMENT_OPTIMAL);
        let color_refs = [color_ref];
        let subpass = vk::SubpassDescription::default()
            .pipeline_bind_point(vk::PipelineBindPoint::GRAPHICS)
            .color_attachments(&color_refs);
        let dep = vk::SubpassDependency::default()
            .src_subpass(vk::SUBPASS_EXTERNAL)
            .dst_subpass(0)
            .src_stage_mask(vk::PipelineStageFlags::COLOR_ATTACHMENT_OUTPUT)
            .src_access_mask(vk::AccessFlags::empty())
            .dst_stage_mask(vk::PipelineStageFlags::COLOR_ATTACHMENT_OUTPUT)
            .dst_access_mask(vk::AccessFlags::COLOR_ATTACHMENT_WRITE);
        let atts = [color_att];
        let subs = [subpass];
        let deps = [dep];
        let rp_info = vk::RenderPassCreateInfo::default()
            .attachments(&atts)
            .subpasses(&subs)
            .dependencies(&deps);
        unsafe { device.create_render_pass(&rp_info, None) }
            .map_err(|e| format!("vkCreateRenderPass falló: {e:?}"))
    }

    fn create_pipeline(
        device: &Device,
        render_pass: vk::RenderPass,
        pipeline_layout: vk::PipelineLayout,
    ) -> Result<vk::Pipeline, String> {
        let vs_words = build_quad_vertex_spirv();
        let fs_words = build_quad_fragment_spirv();

        let vs_info = vk::ShaderModuleCreateInfo::default().code(&vs_words);
        let fs_info = vk::ShaderModuleCreateInfo::default().code(&fs_words);
        let vs_mod = unsafe { device.create_shader_module(&vs_info, None) }
            .map_err(|e| format!("vkCreateShaderModule(VS) falló: {e:?}"))?;
        let fs_mod = unsafe { device.create_shader_module(&fs_info, None) }.map_err(|e| {
            unsafe {
                device.destroy_shader_module(vs_mod, None);
            }
            format!("vkCreateShaderModule(FS) falló: {e:?}")
        })?;

        let stages = [
            vk::PipelineShaderStageCreateInfo::default()
                .stage(vk::ShaderStageFlags::VERTEX)
                .module(vs_mod)
                .name(c"main"),
            vk::PipelineShaderStageCreateInfo::default()
                .stage(vk::ShaderStageFlags::FRAGMENT)
                .module(fs_mod)
                .name(c"main"),
        ];

        let stride = (FLOATS_PER_VERTEX * 4) as u32;
        let bindings = [vk::VertexInputBindingDescription::default()
            .binding(0)
            .stride(stride)
            .input_rate(vk::VertexInputRate::VERTEX)];
        let attrs = [
            vk::VertexInputAttributeDescription::default()
                .location(0)
                .binding(0)
                .format(vk::Format::R32G32_SFLOAT)
                .offset(0),
            vk::VertexInputAttributeDescription::default()
                .location(1)
                .binding(0)
                .format(vk::Format::R32G32_SFLOAT)
                .offset(8),
            vk::VertexInputAttributeDescription::default()
                .location(2)
                .binding(0)
                .format(vk::Format::R32G32B32A32_SFLOAT)
                .offset(16),
        ];
        let vi = vk::PipelineVertexInputStateCreateInfo::default()
            .vertex_binding_descriptions(&bindings)
            .vertex_attribute_descriptions(&attrs);

        let ia = vk::PipelineInputAssemblyStateCreateInfo::default()
            .topology(vk::PrimitiveTopology::TRIANGLE_LIST)
            .primitive_restart_enable(false);

        let vp = vk::PipelineViewportStateCreateInfo::default()
            .viewport_count(1)
            .scissor_count(1);

        let rs = vk::PipelineRasterizationStateCreateInfo::default()
            .depth_clamp_enable(false)
            .rasterizer_discard_enable(false)
            .polygon_mode(vk::PolygonMode::FILL)
            .cull_mode(vk::CullModeFlags::NONE)
            .front_face(vk::FrontFace::COUNTER_CLOCKWISE)
            .line_width(1.0);

        let ms = vk::PipelineMultisampleStateCreateInfo::default()
            .rasterization_samples(vk::SampleCountFlags::TYPE_1);

        let blend_att = vk::PipelineColorBlendAttachmentState::default()
            .blend_enable(true)
            .src_color_blend_factor(vk::BlendFactor::ONE)
            .dst_color_blend_factor(vk::BlendFactor::ONE_MINUS_SRC_ALPHA)
            .color_blend_op(vk::BlendOp::ADD)
            .src_alpha_blend_factor(vk::BlendFactor::ONE)
            .dst_alpha_blend_factor(vk::BlendFactor::ONE_MINUS_SRC_ALPHA)
            .alpha_blend_op(vk::BlendOp::ADD)
            .color_write_mask(vk::ColorComponentFlags::RGBA);
        let blend_atts = [blend_att];
        let cb = vk::PipelineColorBlendStateCreateInfo::default().attachments(&blend_atts);

        let dyn_states = [vk::DynamicState::VIEWPORT, vk::DynamicState::SCISSOR];
        let ds = vk::PipelineDynamicStateCreateInfo::default().dynamic_states(&dyn_states);

        let gp_info = vk::GraphicsPipelineCreateInfo::default()
            .stages(&stages)
            .vertex_input_state(&vi)
            .input_assembly_state(&ia)
            .viewport_state(&vp)
            .rasterization_state(&rs)
            .multisample_state(&ms)
            .color_blend_state(&cb)
            .dynamic_state(&ds)
            .layout(pipeline_layout)
            .render_pass(render_pass)
            .subpass(0);

        let res = unsafe {
            device.create_graphics_pipelines(vk::PipelineCache::null(), &[gp_info], None)
        };
        unsafe {
            device.destroy_shader_module(vs_mod, None);
            device.destroy_shader_module(fs_mod, None);
        }

        match res {
            Ok(mut pipes) if !pipes.is_empty() => Ok(pipes.remove(0)),
            Ok(_) => Err("create_graphics_pipelines devolvió vacío".to_string()),
            Err((_, e)) => Err(format!("vkCreateGraphicsPipelines falló: {e:?}")),
        }
    }

    fn find_memory_type(
        mem_props: &vk::PhysicalDeviceMemoryProperties,
        type_bits: u32,
        required: vk::MemoryPropertyFlags,
    ) -> Option<u32> {
        for i in 0..mem_props.memory_type_count {
            if (type_bits & (1 << i)) != 0
                && mem_props.memory_types[i as usize]
                    .property_flags
                    .contains(required)
            {
                return Some(i);
            }
        }
        None
    }

    fn create_buffer(
        device: &Device,
        mem_props: &vk::PhysicalDeviceMemoryProperties,
        size: vk::DeviceSize,
        usage: vk::BufferUsageFlags,
        props: vk::MemoryPropertyFlags,
    ) -> Result<(vk::Buffer, vk::DeviceMemory), String> {
        let info = vk::BufferCreateInfo::default()
            .size(size)
            .usage(usage)
            .sharing_mode(vk::SharingMode::EXCLUSIVE);
        let buf = unsafe { device.create_buffer(&info, None) }
            .map_err(|e| format!("vkCreateBuffer falló: {e:?}"))?;
        let req = unsafe { device.get_buffer_memory_requirements(buf) };
        let mem_idx = Self::find_memory_type(mem_props, req.memory_type_bits, props)
            .ok_or_else(|| "No hay tipo de memoria compatible para buffer".to_string())?;
        let alloc = vk::MemoryAllocateInfo::default()
            .allocation_size(req.size)
            .memory_type_index(mem_idx);
        let mem = unsafe { device.allocate_memory(&alloc, None) }.map_err(|e| {
            unsafe {
                device.destroy_buffer(buf, None);
            }
            format!("vkAllocateMemory falló: {e:?}")
        })?;
        unsafe { device.bind_buffer_memory(buf, mem, 0) }
            .map_err(|e| format!("vkBindBufferMemory falló: {e:?}"))?;
        Ok((buf, mem))
    }

    fn create_vertex_buffer(
        device: &Device,
        mem_props: &vk::PhysicalDeviceMemoryProperties,
        quad_capacity: usize,
    ) -> Result<(vk::Buffer, vk::DeviceMemory, *mut f32), String> {
        let bytes = (quad_capacity * VERTICES_PER_QUAD * FLOATS_PER_VERTEX * 4) as vk::DeviceSize;
        let (buf, mem) = Self::create_buffer(
            device,
            mem_props,
            bytes,
            vk::BufferUsageFlags::VERTEX_BUFFER,
            vk::MemoryPropertyFlags::HOST_VISIBLE | vk::MemoryPropertyFlags::HOST_COHERENT,
        )?;
        let ptr = unsafe { device.map_memory(mem, 0, bytes, vk::MemoryMapFlags::empty()) }
            .map_err(|e| format!("vkMapMemory(VB) falló: {e:?}"))?;
        Ok((buf, mem, ptr as *mut f32))
    }

    fn create_static_index_buffer(
        device: &Device,
        mem_props: &vk::PhysicalDeviceMemoryProperties,
        quad_capacity: usize,
    ) -> Result<(vk::Buffer, vk::DeviceMemory), String> {
        let count = quad_capacity * INDICES_PER_QUAD;
        let bytes = (count * std::mem::size_of::<u32>()) as vk::DeviceSize;
        let (buf, mem) = Self::create_buffer(
            device,
            mem_props,
            bytes,
            vk::BufferUsageFlags::INDEX_BUFFER,
            vk::MemoryPropertyFlags::HOST_VISIBLE | vk::MemoryPropertyFlags::HOST_COHERENT,
        )?;
        let ptr = unsafe { device.map_memory(mem, 0, bytes, vk::MemoryMapFlags::empty()) }
            .map_err(|e| format!("vkMapMemory(IB) falló: {e:?}"))? as *mut u32;
        unsafe {
            let out = std::slice::from_raw_parts_mut(ptr, count);
            for q in 0..quad_capacity {
                let base = (q * 4) as u32;
                let off = q * 6;
                out[off] = base;
                out[off + 1] = base + 1;
                out[off + 2] = base + 2;
                out[off + 3] = base;
                out[off + 4] = base + 2;
                out[off + 5] = base + 3;
            }
            device.unmap_memory(mem);
        }
        Ok((buf, mem))
    }

    fn destroy_swapchain_only(&mut self) {
        unsafe {
            let _ = self.device.device_wait_idle();
        }
        if let Some(sc) = self.swapchain.take() {
            unsafe {
                for sem in sc.render_finished {
                    self.device.destroy_semaphore(sem, None);
                }
                for fb in sc.framebuffers {
                    self.device.destroy_framebuffer(fb, None);
                }
                for view in sc.views {
                    self.device.destroy_image_view(view, None);
                }
                self.swapchain_loader.destroy_swapchain(sc.swapchain, None);
            }
        }
    }

    fn destroy_surface_and_window(&mut self) {
        self.destroy_swapchain_only();
        if self.surface != vk::SurfaceKHR::null() {
            unsafe {
                self.surface_loader.destroy_surface(self.surface, None);
            }
            self.surface = vk::SurfaceKHR::null();
        }
        if !self.native_window.is_null() {
            if let Some(fns) = android_window_fns() {
                unsafe {
                    (fns.release_window)(self.native_window);
                }
            }
            self.native_window = std::ptr::null_mut();
        }
    }

    fn attach_surface(
        &mut self,
        env: &mut JNIEnv,
        surface_obj: &JObject,
        width: u32,
        height: u32,
    ) -> Result<(), String> {
        self.destroy_surface_and_window();
        self.requested_width = width.max(1);
        self.requested_height = height.max(1);

        let Some(fns) = android_window_fns() else {
            return Err("libandroid.so / ANativeWindow_fromSurface no disponible".to_string());
        };
        let win = unsafe { (fns.from_surface)(env.get_raw(), surface_obj.as_raw()) };
        if win.is_null() {
            return Err("ANativeWindow_fromSurface devolvió null".to_string());
        }
        self.native_window = win;

        let create_info =
            vk::AndroidSurfaceCreateInfoKHR::default().window(win as *mut vk::ANativeWindow);
        let surf = unsafe {
            self.android_surface_loader
                .create_android_surface(&create_info, None)
        }
        .map_err(|e| {
            unsafe {
                (fns.release_window)(win);
            }
            self.native_window = std::ptr::null_mut();
            format!("vkCreateAndroidSurfaceKHR falló: {e:?}")
        })?;
        self.surface = surf;

        let present_ok = unsafe {
            self.surface_loader.get_physical_device_surface_support(
                self.phys_device,
                self.queue_family_index,
                surf,
            )
        }
        .unwrap_or(false);
        if !present_ok {
            self.destroy_surface_and_window();
            return Err("La cola gráfica Vulkan no soporta presentación en Android".to_string());
        }

        self.recreate_swapchain()
    }

    fn resize(&mut self, width: u32, height: u32) {
        let w = width.max(1);
        let h = height.max(1);
        if self.requested_width != w || self.requested_height != h {
            self.requested_width = w;
            self.requested_height = h;
            self.swapchain_dirty = true;
        }
    }

    fn recreate_swapchain(&mut self) -> Result<(), String> {
        if self.surface == vk::SurfaceKHR::null() {
            return Err("Sin superficie Android adjunta".to_string());
        }
        self.destroy_swapchain_only();

        let caps = unsafe {
            self.surface_loader
                .get_physical_device_surface_capabilities(self.phys_device, self.surface)
        }
        .map_err(|e| format!("get_physical_device_surface_capabilities falló: {e:?}"))?;

        let formats = unsafe {
            self.surface_loader
                .get_physical_device_surface_formats(self.phys_device, self.surface)
        }
        .map_err(|e| format!("get_physical_device_surface_formats falló: {e:?}"))?;

        let chosen_format = formats
            .iter()
            .copied()
            .find(|f| f.format == vk::Format::R8G8B8A8_UNORM)
            .or_else(|| {
                formats
                    .iter()
                    .copied()
                    .find(|f| f.format == vk::Format::B8G8R8A8_UNORM)
            })
            .or_else(|| formats.first().copied())
            .ok_or_else(|| "Sin formatos de superficie Vulkan".to_string())?;

        // Si el swapchain usa B8G8R8A8 u otro formato distinto al RenderPass actual, recrear RenderPass + Pipeline
        if chosen_format.format != self.render_pass_format {
            let new_rp = Self::create_render_pass(&self.device, chosen_format.format)?;
            let new_pipe =
                Self::create_pipeline(&self.device, new_rp, self.pipeline_layout)?;
            unsafe {
                self.device.destroy_pipeline(self.pipeline, None);
                self.device.destroy_render_pass(self.render_pass, None);
            }
            self.render_pass_format = chosen_format.format;
            self.render_pass = new_rp;
            self.pipeline = new_pipe;
        }

        let extent = if caps.current_extent.width != u32::MAX
            && caps.current_extent.height != u32::MAX
            && caps.current_extent.width > 0
            && caps.current_extent.height > 0
        {
            caps.current_extent
        } else {
            let min_w = caps.min_image_extent.width.max(1);
            let max_w = caps.max_image_extent.width.max(min_w);
            let min_h = caps.min_image_extent.height.max(1);
            let max_h = caps.max_image_extent.height.max(min_h);
            vk::Extent2D {
                width: self.requested_width.clamp(min_w, max_w),
                height: self.requested_height.clamp(min_h, max_h),
            }
        };

        if extent.width == 0 || extent.height == 0 {
            return Err("Extensión de swapchain nula".to_string());
        }

        let desired_images = caps.min_image_count.saturating_add(1).max(2);
        let image_count = if caps.max_image_count > 0 {
            desired_images
                .min(caps.max_image_count)
                .max(caps.min_image_count)
        } else {
            desired_images
        };

        let pre_transform = if caps
            .supported_transforms
            .contains(vk::SurfaceTransformFlagsKHR::IDENTITY)
        {
            vk::SurfaceTransformFlagsKHR::IDENTITY
        } else {
            caps.current_transform
        };

        let composite_alpha = [
            vk::CompositeAlphaFlagsKHR::INHERIT,
            vk::CompositeAlphaFlagsKHR::OPAQUE,
            vk::CompositeAlphaFlagsKHR::PRE_MULTIPLIED,
            vk::CompositeAlphaFlagsKHR::POST_MULTIPLIED,
        ]
        .into_iter()
        .find(|flag| caps.supported_composite_alpha.contains(*flag))
        .unwrap_or(vk::CompositeAlphaFlagsKHR::OPAQUE);

        let image_usage = if caps
            .supported_usage_flags
            .contains(vk::ImageUsageFlags::COLOR_ATTACHMENT)
        {
            vk::ImageUsageFlags::COLOR_ATTACHMENT
        } else {
            caps.supported_usage_flags
        };

        let sc_info = vk::SwapchainCreateInfoKHR::default()
            .surface(self.surface)
            .min_image_count(image_count)
            .image_format(chosen_format.format)
            .image_color_space(chosen_format.color_space)
            .image_extent(extent)
            .image_array_layers(1)
            .image_usage(image_usage)
            .image_sharing_mode(vk::SharingMode::EXCLUSIVE)
            .pre_transform(pre_transform)
            .composite_alpha(composite_alpha)
            .present_mode(vk::PresentModeKHR::FIFO)
            .clipped(true);

        let swapchain = unsafe { self.swapchain_loader.create_swapchain(&sc_info, None) }
            .map_err(|e| format!("vkCreateSwapchainKHR falló: {e:?}"))?;

        let images = unsafe { self.swapchain_loader.get_swapchain_images(swapchain) }.map_err(
            |e| {
                unsafe {
                    self.swapchain_loader.destroy_swapchain(swapchain, None);
                }
                format!("get_swapchain_images falló: {e:?}")
            },
        )?;

        let mut views = Vec::with_capacity(images.len());
        let mut framebuffers = Vec::with_capacity(images.len());
        let mut render_finished = Vec::with_capacity(images.len());
        let sem_info = vk::SemaphoreCreateInfo::default();

        for &img in &images {
            let iv_info = vk::ImageViewCreateInfo::default()
                .image(img)
                .view_type(vk::ImageViewType::TYPE_2D)
                .format(chosen_format.format)
                .subresource_range(
                    vk::ImageSubresourceRange::default()
                        .aspect_mask(vk::ImageAspectFlags::COLOR)
                        .base_mip_level(0)
                        .level_count(1)
                        .base_array_layer(0)
                        .layer_count(1),
                );
            let view = match unsafe { self.device.create_image_view(&iv_info, None) } {
                Ok(v) => v,
                Err(e) => {
                    unsafe {
                        for sem in render_finished {
                            self.device.destroy_semaphore(sem, None);
                        }
                        for fb in framebuffers {
                            self.device.destroy_framebuffer(fb, None);
                        }
                        for v in views {
                            self.device.destroy_image_view(v, None);
                        }
                        self.swapchain_loader.destroy_swapchain(swapchain, None);
                    }
                    return Err(format!("vkCreateImageView(swapchain) falló: {e:?}"));
                }
            };
            views.push(view);

            let atts = [view];
            let fb_info = vk::FramebufferCreateInfo::default()
                .render_pass(self.render_pass)
                .attachments(&atts)
                .width(extent.width)
                .height(extent.height)
                .layers(1);
            let fb = match unsafe { self.device.create_framebuffer(&fb_info, None) } {
                Ok(f) => f,
                Err(e) => {
                    unsafe {
                        for sem in render_finished {
                            self.device.destroy_semaphore(sem, None);
                        }
                        for f in framebuffers {
                            self.device.destroy_framebuffer(f, None);
                        }
                        for v in views {
                            self.device.destroy_image_view(v, None);
                        }
                        self.swapchain_loader.destroy_swapchain(swapchain, None);
                    }
                    return Err(format!("vkCreateFramebuffer falló: {e:?}"));
                }
            };
            framebuffers.push(fb);

            let sem = match unsafe { self.device.create_semaphore(&sem_info, None) } {
                Ok(s) => s,
                Err(e) => {
                    unsafe {
                        for s in render_finished {
                            self.device.destroy_semaphore(s, None);
                        }
                        for f in framebuffers {
                            self.device.destroy_framebuffer(f, None);
                        }
                        for v in views {
                            self.device.destroy_image_view(v, None);
                        }
                        self.swapchain_loader.destroy_swapchain(swapchain, None);
                    }
                    return Err(format!("vkCreateSemaphore(present) falló: {e:?}"));
                }
            };
            render_finished.push(sem);
        }

        self.swapchain = Some(SwapchainResources {
            swapchain,
            extent,
            views,
            framebuffers,
            render_finished,
        });
        self.swapchain_dirty = false;
        Ok(())
    }

    fn alloc_descriptor_set(&mut self) -> Result<(vk::DescriptorSet, usize), String> {
        let mut chosen_pool = self
            .descriptor_pools
            .iter()
            .enumerate()
            .find(|(_, (_, used))| *used < DESCRIPTORS_PER_POOL)
            .map(|(idx, (pool, _))| (idx, *pool));

        if chosen_pool.is_none() {
            let pool_sizes = [vk::DescriptorPoolSize::default()
                .ty(vk::DescriptorType::COMBINED_IMAGE_SAMPLER)
                .descriptor_count(DESCRIPTORS_PER_POOL)];
            let dp_info = vk::DescriptorPoolCreateInfo::default()
                .flags(vk::DescriptorPoolCreateFlags::FREE_DESCRIPTOR_SET)
                .max_sets(DESCRIPTORS_PER_POOL)
                .pool_sizes(&pool_sizes);
            let new_pool = unsafe { self.device.create_descriptor_pool(&dp_info, None) }
                .map_err(|e| format!("vkCreateDescriptorPool falló: {e:?}"))?;
            let idx = self.descriptor_pools.len();
            self.descriptor_pools.push((new_pool, 0));
            chosen_pool = Some((idx, new_pool));
        }

        let (pool_idx, pool) = chosen_pool.unwrap();
        let layouts = [self.descriptor_set_layout];
        let alloc_info = vk::DescriptorSetAllocateInfo::default()
            .descriptor_pool(pool)
            .set_layouts(&layouts);
        let mut sets = unsafe { self.device.allocate_descriptor_sets(&alloc_info) }
            .map_err(|e| format!("vkAllocateDescriptorSets falló: {e:?}"))?;
        self.descriptor_pools[pool_idx].1 += 1;
        Ok((sets.remove(0), pool_idx))
    }

    fn create_sampler(&self, linear_filter: bool) -> Result<vk::Sampler, String> {
        let filter = if linear_filter {
            vk::Filter::LINEAR
        } else {
            vk::Filter::NEAREST
        };
        let sampler_info = vk::SamplerCreateInfo::default()
            .mag_filter(filter)
            .min_filter(filter)
            .mipmap_mode(vk::SamplerMipmapMode::NEAREST)
            .address_mode_u(vk::SamplerAddressMode::CLAMP_TO_EDGE)
            .address_mode_v(vk::SamplerAddressMode::CLAMP_TO_EDGE)
            .address_mode_w(vk::SamplerAddressMode::CLAMP_TO_EDGE)
            .anisotropy_enable(false)
            .max_anisotropy(1.0)
            .min_lod(0.0)
            .max_lod(0.0);
        unsafe { self.device.create_sampler(&sampler_info, None) }
            .map_err(|e| format!("vkCreateSampler falló: {e:?}"))
    }

    fn upload_texture_rgba8(
        &mut self,
        tex_id: i32,
        width: u32,
        height: u32,
        rgba_bytes: &[u8],
        linear_filter: bool,
    ) -> Result<(), String> {
        if width == 0 || height == 0 {
            return Err("Dimensiones de textura inválidas".to_string());
        }
        let expected_len = (width as usize) * (height as usize) * 4;
        if rgba_bytes.len() < expected_len {
            return Err("Buffer RGBA insuficiente para textura Vulkan".to_string());
        }
        self.delete_texture(tex_id);

        let byte_size = expected_len as vk::DeviceSize;
        let (staging_buf, staging_mem) = Self::create_buffer(
            &self.device,
            &self.mem_props,
            byte_size,
            vk::BufferUsageFlags::TRANSFER_SRC,
            vk::MemoryPropertyFlags::HOST_VISIBLE | vk::MemoryPropertyFlags::HOST_COHERENT,
        )?;

        unsafe {
            let ptr = self
                .device
                .map_memory(staging_mem, 0, byte_size, vk::MemoryMapFlags::empty())
                .map_err(|e| format!("vkMapMemory(staging) falló: {e:?}"))?
                as *mut u8;
            std::ptr::copy_nonoverlapping(rgba_bytes.as_ptr(), ptr, expected_len);
            self.device.unmap_memory(staging_mem);
        }

        let img_info = vk::ImageCreateInfo::default()
            .image_type(vk::ImageType::TYPE_2D)
            .format(vk::Format::R8G8B8A8_UNORM)
            .extent(vk::Extent3D {
                width,
                height,
                depth: 1,
            })
            .mip_levels(1)
            .array_layers(1)
            .samples(vk::SampleCountFlags::TYPE_1)
            .tiling(vk::ImageTiling::OPTIMAL)
            .usage(vk::ImageUsageFlags::TRANSFER_DST | vk::ImageUsageFlags::SAMPLED)
            .sharing_mode(vk::SharingMode::EXCLUSIVE)
            .initial_layout(vk::ImageLayout::UNDEFINED);

        let image = unsafe { self.device.create_image(&img_info, None) }.map_err(|e| {
            unsafe {
                self.device.destroy_buffer(staging_buf, None);
                self.device.free_memory(staging_mem, None);
            }
            format!("vkCreateImage falló: {e:?}")
        })?;
        let req = unsafe { self.device.get_image_memory_requirements(image) };
        let Some(mem_idx) = Self::find_memory_type(
            &self.mem_props,
            req.memory_type_bits,
            vk::MemoryPropertyFlags::DEVICE_LOCAL,
        )
        .or_else(|| {
            Self::find_memory_type(
                &self.mem_props,
                req.memory_type_bits,
                vk::MemoryPropertyFlags::HOST_VISIBLE,
            )
        }) else {
            unsafe {
                self.device.destroy_image(image, None);
                self.device.destroy_buffer(staging_buf, None);
                self.device.free_memory(staging_mem, None);
            }
            return Err("Sin memoria compatible para imagen Vulkan".to_string());
        };

        let alloc = vk::MemoryAllocateInfo::default()
            .allocation_size(req.size)
            .memory_type_index(mem_idx);
        let img_mem = unsafe { self.device.allocate_memory(&alloc, None) }.map_err(|e| {
            unsafe {
                self.device.destroy_image(image, None);
                self.device.destroy_buffer(staging_buf, None);
                self.device.free_memory(staging_mem, None);
            }
            format!("vkAllocateMemory(image) falló: {e:?}")
        })?;
        if let Err(e) = unsafe { self.device.bind_image_memory(image, img_mem, 0) } {
            unsafe {
                self.device.destroy_image(image, None);
                self.device.free_memory(img_mem, None);
                self.device.destroy_buffer(staging_buf, None);
                self.device.free_memory(staging_mem, None);
            }
            return Err(format!("vkBindImageMemory falló: {e:?}"));
        }

        // Grabar copia staging -> imagen
        unsafe {
            let _ = self
                .device
                .reset_command_buffer(self.transfer_cmd_buf, vk::CommandBufferResetFlags::empty());
            let begin = vk::CommandBufferBeginInfo::default()
                .flags(vk::CommandBufferUsageFlags::ONE_TIME_SUBMIT);
            self.device
                .begin_command_buffer(self.transfer_cmd_buf, &begin)
                .map_err(|e| format!("begin_command_buffer(transfer) falló: {e:?}"))?;

            let sub = vk::ImageSubresourceRange::default()
                .aspect_mask(vk::ImageAspectFlags::COLOR)
                .base_mip_level(0)
                .level_count(1)
                .base_array_layer(0)
                .layer_count(1);

            let barrier_to_dst = vk::ImageMemoryBarrier::default()
                .old_layout(vk::ImageLayout::UNDEFINED)
                .new_layout(vk::ImageLayout::TRANSFER_DST_OPTIMAL)
                .src_queue_family_index(vk::QUEUE_FAMILY_IGNORED)
                .dst_queue_family_index(vk::QUEUE_FAMILY_IGNORED)
                .image(image)
                .subresource_range(sub)
                .src_access_mask(vk::AccessFlags::empty())
                .dst_access_mask(vk::AccessFlags::TRANSFER_WRITE);
            self.device.cmd_pipeline_barrier(
                self.transfer_cmd_buf,
                vk::PipelineStageFlags::TOP_OF_PIPE,
                vk::PipelineStageFlags::TRANSFER,
                vk::DependencyFlags::empty(),
                &[],
                &[],
                &[barrier_to_dst],
            );

            let region = vk::BufferImageCopy::default()
                .buffer_offset(0)
                .buffer_row_length(0)
                .buffer_image_height(0)
                .image_subresource(
                    vk::ImageSubresourceLayers::default()
                        .aspect_mask(vk::ImageAspectFlags::COLOR)
                        .mip_level(0)
                        .base_array_layer(0)
                        .layer_count(1),
                )
                .image_offset(vk::Offset3D { x: 0, y: 0, z: 0 })
                .image_extent(vk::Extent3D {
                    width,
                    height,
                    depth: 1,
                });
            self.device.cmd_copy_buffer_to_image(
                self.transfer_cmd_buf,
                staging_buf,
                image,
                vk::ImageLayout::TRANSFER_DST_OPTIMAL,
                &[region],
            );

            let barrier_to_read = vk::ImageMemoryBarrier::default()
                .old_layout(vk::ImageLayout::TRANSFER_DST_OPTIMAL)
                .new_layout(vk::ImageLayout::SHADER_READ_ONLY_OPTIMAL)
                .src_queue_family_index(vk::QUEUE_FAMILY_IGNORED)
                .dst_queue_family_index(vk::QUEUE_FAMILY_IGNORED)
                .image(image)
                .subresource_range(sub)
                .src_access_mask(vk::AccessFlags::TRANSFER_WRITE)
                .dst_access_mask(vk::AccessFlags::SHADER_READ);
            self.device.cmd_pipeline_barrier(
                self.transfer_cmd_buf,
                vk::PipelineStageFlags::TRANSFER,
                vk::PipelineStageFlags::FRAGMENT_SHADER,
                vk::DependencyFlags::empty(),
                &[],
                &[],
                &[barrier_to_read],
            );

            self.device
                .end_command_buffer(self.transfer_cmd_buf)
                .map_err(|e| format!("end_command_buffer(transfer) falló: {e:?}"))?;

            let cmd_arr = [self.transfer_cmd_buf];
            let submit = vk::SubmitInfo::default().command_buffers(&cmd_arr);
            self.device
                .reset_fences(&[self.transfer_fence])
                .map_err(|e| format!("reset_fences(transfer) falló: {e:?}"))?;
            self.device
                .queue_submit(self.queue, &[submit], self.transfer_fence)
                .map_err(|e| format!("queue_submit(transfer) falló: {e:?}"))?;
            self.device
                .wait_for_fences(&[self.transfer_fence], true, u64::MAX)
                .map_err(|e| format!("wait_for_fences(transfer) falló: {e:?}"))?;

            self.device.destroy_buffer(staging_buf, None);
            self.device.free_memory(staging_mem, None);
        }

        let iv_info = vk::ImageViewCreateInfo::default()
            .image(image)
            .view_type(vk::ImageViewType::TYPE_2D)
            .format(vk::Format::R8G8B8A8_UNORM)
            .subresource_range(
                vk::ImageSubresourceRange::default()
                    .aspect_mask(vk::ImageAspectFlags::COLOR)
                    .base_mip_level(0)
                    .level_count(1)
                    .base_array_layer(0)
                    .layer_count(1),
            );
        let view = unsafe { self.device.create_image_view(&iv_info, None) }
            .map_err(|e| format!("vkCreateImageView(tex) falló: {e:?}"))?;
        let sampler = self.create_sampler(linear_filter)?;
        let (descriptor_set, pool_index) = self.alloc_descriptor_set()?;

        let img_desc = vk::DescriptorImageInfo::default()
            .image_layout(vk::ImageLayout::SHADER_READ_ONLY_OPTIMAL)
            .image_view(view)
            .sampler(sampler);
        let img_descs = [img_desc];
        let write = vk::WriteDescriptorSet::default()
            .dst_set(descriptor_set)
            .dst_binding(0)
            .descriptor_type(vk::DescriptorType::COMBINED_IMAGE_SAMPLER)
            .image_info(&img_descs);
        unsafe {
            self.device.update_descriptor_sets(&[write], &[]);
        }

        self.textures.insert(
            tex_id,
            VulkanTexture {
                image,
                memory: img_mem,
                view,
                sampler,
                descriptor_set,
                pool_index,
                linear_filter,
            },
        );
        Ok(())
    }

    fn update_texture_filter(&mut self, tex_id: i32, linear_filter: bool) -> Result<(), String> {
        let Some(existing) = self.textures.get(&tex_id) else {
            return Ok(());
        };
        if existing.linear_filter == linear_filter {
            return Ok(());
        }
        let new_sampler = self.create_sampler(linear_filter)?;
        unsafe {
            let _ = self.device.device_wait_idle();
        }
        let Some(entry) = self.textures.get_mut(&tex_id) else {
            unsafe {
                self.device.destroy_sampler(new_sampler, None);
            }
            return Ok(());
        };
        let old_sampler = entry.sampler;
        entry.sampler = new_sampler;
        entry.linear_filter = linear_filter;

        let img_desc = vk::DescriptorImageInfo::default()
            .image_layout(vk::ImageLayout::SHADER_READ_ONLY_OPTIMAL)
            .image_view(entry.view)
            .sampler(new_sampler);
        let img_descs = [img_desc];
        let write = vk::WriteDescriptorSet::default()
            .dst_set(entry.descriptor_set)
            .dst_binding(0)
            .descriptor_type(vk::DescriptorType::COMBINED_IMAGE_SAMPLER)
            .image_info(&img_descs);
        unsafe {
            self.device.update_descriptor_sets(&[write], &[]);
            self.device.destroy_sampler(old_sampler, None);
        }
        Ok(())
    }

    fn delete_texture(&mut self, tex_id: i32) {
        if let Some(tex) = self.textures.remove(&tex_id) {
            unsafe {
                let _ = self.device.device_wait_idle();
                if let Some((pool, used)) = self.descriptor_pools.get_mut(tex.pool_index) {
                    let _ = self.device.free_descriptor_sets(*pool, &[tex.descriptor_set]);
                    *used = used.saturating_sub(1);
                }
                self.device.destroy_sampler(tex.sampler, None);
                self.device.destroy_image_view(tex.view, None);
                self.device.destroy_image(tex.image, None);
                self.device.free_memory(tex.memory, None);
            }
        }
    }

    fn ensure_vertex_and_index_capacity(&mut self, frame_idx: usize, required_quads: usize) -> Result<(), String> {
        if required_quads > self.index_quad_capacity {
            let new_cap = required_quads.next_power_of_two().max(INITIAL_QUAD_CAPACITY);
            unsafe {
                let _ = self.device.device_wait_idle();
                self.device.destroy_buffer(self.index_buf, None);
                self.device.free_memory(self.index_mem, None);
            }
            let (buf, mem) =
                Self::create_static_index_buffer(&self.device, &self.mem_props, new_cap)?;
            self.index_buf = buf;
            self.index_mem = mem;
            self.index_quad_capacity = new_cap;
        }
        if required_quads > self.frames[frame_idx].vertex_quad_capacity {
            let new_cap = required_quads.next_power_of_two().max(INITIAL_QUAD_CAPACITY);
            unsafe {
                let _ = self.device.device_wait_idle();
                let f = &mut self.frames[frame_idx];
                self.device.unmap_memory(f.vertex_mem);
                self.device.destroy_buffer(f.vertex_buf, None);
                self.device.free_memory(f.vertex_mem, None);
            }
            let (buf, mem, ptr) =
                Self::create_vertex_buffer(&self.device, &self.mem_props, new_cap)?;
            let f = &mut self.frames[frame_idx];
            f.vertex_buf = buf;
            f.vertex_mem = mem;
            f.vertex_mapped = ptr;
            f.vertex_quad_capacity = new_cap;
        }
        Ok(())
    }

    fn render_frame(
        &mut self,
        clear_rgba: [f32; 4],
        view_w: f32,
        view_h: f32,
        vertices: &[f32],
        batches: &[BatchDrawCmd],
    ) -> i32 {
        if self.surface == vk::SurfaceKHR::null() {
            return 1;
        }
        if self.swapchain.is_none() || self.swapchain_dirty {
            if self.recreate_swapchain().is_err() {
                return 1;
            }
        }

        let frame_idx = self.current_frame;
        let in_flight = self.frames[frame_idx].in_flight;
        let image_available = self.frames[frame_idx].image_available;

        unsafe {
            if let Err(e) = self.device.wait_for_fences(&[in_flight], true, u64::MAX) {
                self.last_error = format!("wait_for_fences falló: {e:?}");
                return -1;
            }
        }

        let total_quads = vertices.len() / (VERTICES_PER_QUAD * FLOATS_PER_VERTEX);
        if let Err(err) = self.ensure_vertex_and_index_capacity(frame_idx, total_quads.max(1)) {
            self.last_error = err;
            return -1;
        }

        let Some(sc_res) = self.swapchain.as_ref() else {
            return 1;
        };
        let swapchain = sc_res.swapchain;
        let extent = sc_res.extent;

        let acquire = unsafe {
            self.swapchain_loader
                .acquire_next_image(swapchain, u64::MAX, image_available, vk::Fence::null())
        };
        let img_index = match acquire {
            Ok((idx, suboptimal)) => {
                if suboptimal {
                    self.swapchain_dirty = true;
                }
                idx
            }
            Err(vk::Result::ERROR_OUT_OF_DATE_KHR) => {
                self.swapchain_dirty = true;
                return 1;
            }
            Err(vk::Result::ERROR_SURFACE_LOST_KHR) => {
                self.destroy_surface_and_window();
                self.swapchain_dirty = true;
                return 2;
            }
            Err(e) => {
                self.last_error = format!("acquire_next_image falló: {e:?}");
                return -1;
            }
        };

        let img_usize = img_index as usize;
        let Some(&framebuffer) = sc_res.framebuffers.get(img_usize) else {
            self.swapchain_dirty = true;
            return 1;
        };
        let Some(&render_finished) = sc_res.render_finished.get(img_usize) else {
            self.swapchain_dirty = true;
            return 1;
        };
        let cmd_buf = self.frames[frame_idx].cmd_buf;
        let vertex_buf = self.frames[frame_idx].vertex_buf;
        let vertex_mapped = self.frames[frame_idx].vertex_mapped;

        if !vertices.is_empty() && !vertex_mapped.is_null() {
            unsafe {
                std::ptr::copy_nonoverlapping(vertices.as_ptr(), vertex_mapped, vertices.len());
            }
        }

        unsafe {
            if let Err(e) = self.device.reset_fences(&[in_flight]) {
                self.last_error = format!("reset_fences falló: {e:?}");
                return -1;
            }
            if let Err(e) = self
                .device
                .reset_command_buffer(cmd_buf, vk::CommandBufferResetFlags::empty())
            {
                self.last_error = format!("reset_command_buffer falló: {e:?}");
                return -1;
            }
            let begin = vk::CommandBufferBeginInfo::default()
                .flags(vk::CommandBufferUsageFlags::ONE_TIME_SUBMIT);
            if let Err(e) = self.device.begin_command_buffer(cmd_buf, &begin) {
                self.last_error = format!("begin_command_buffer falló: {e:?}");
                return -1;
            }

            let clear_values = [vk::ClearValue {
                color: vk::ClearColorValue {
                    float32: clear_rgba,
                },
            }];
            let rp_begin = vk::RenderPassBeginInfo::default()
                .render_pass(self.render_pass)
                .framebuffer(framebuffer)
                .render_area(vk::Rect2D {
                    offset: vk::Offset2D { x: 0, y: 0 },
                    extent,
                })
                .clear_values(&clear_values);

            self.device
                .cmd_begin_render_pass(cmd_buf, &rp_begin, vk::SubpassContents::INLINE);

            if !batches.is_empty() && total_quads > 0 {
                self.device
                    .cmd_bind_pipeline(cmd_buf, vk::PipelineBindPoint::GRAPHICS, self.pipeline);

                let viewport = vk::Viewport {
                    x: 0.0,
                    y: 0.0,
                    width: extent.width as f32,
                    height: extent.height as f32,
                    min_depth: 0.0,
                    max_depth: 1.0,
                };
                let scissor = vk::Rect2D {
                    offset: vk::Offset2D { x: 0, y: 0 },
                    extent,
                };
                self.device.cmd_set_viewport(cmd_buf, 0, &[viewport]);
                self.device.cmd_set_scissor(cmd_buf, 0, &[scissor]);

                let safe_w = view_w.max(1.0);
                let safe_h = view_h.max(1.0);
                let push_floats: [f32; 4] = [2.0 / safe_w, 2.0 / safe_h, -1.0, -1.0];
                let push_bytes = std::slice::from_raw_parts(
                    push_floats.as_ptr() as *const u8,
                    std::mem::size_of::<[f32; 4]>(),
                );
                self.device.cmd_push_constants(
                    cmd_buf,
                    self.pipeline_layout,
                    vk::ShaderStageFlags::VERTEX,
                    0,
                    push_bytes,
                );

                self.device
                    .cmd_bind_vertex_buffers(cmd_buf, 0, &[vertex_buf], &[0]);
                self.device
                    .cmd_bind_index_buffer(cmd_buf, self.index_buf, 0, vk::IndexType::UINT32);

                for cmd in batches {
                    if cmd.quad_count <= 0 || cmd.first_quad < 0 {
                        continue;
                    }
                    let first_q = cmd.first_quad as usize;
                    let count_q = cmd.quad_count as usize;
                    if first_q + count_q > total_quads {
                        continue;
                    }
                    let Some(tex) = self.textures.get(&cmd.tex_id) else {
                        continue;
                    };
                    self.device.cmd_bind_descriptor_sets(
                        cmd_buf,
                        vk::PipelineBindPoint::GRAPHICS,
                        self.pipeline_layout,
                        0,
                        &[tex.descriptor_set],
                        &[],
                    );
                    self.device.cmd_draw_indexed(
                        cmd_buf,
                        (count_q * INDICES_PER_QUAD) as u32,
                        1,
                        (first_q * INDICES_PER_QUAD) as u32,
                        0,
                        0,
                    );
                }
            }

            self.device.cmd_end_render_pass(cmd_buf);
            if let Err(e) = self.device.end_command_buffer(cmd_buf) {
                self.last_error = format!("end_command_buffer falló: {e:?}");
                return -1;
            }

            let wait_sems = [image_available];
            let wait_stages = [vk::PipelineStageFlags::COLOR_ATTACHMENT_OUTPUT];
            let cmd_arr = [cmd_buf];
            let sig_sems = [render_finished];
            let submit = vk::SubmitInfo::default()
                .wait_semaphores(&wait_sems)
                .wait_dst_stage_mask(&wait_stages)
                .command_buffers(&cmd_arr)
                .signal_semaphores(&sig_sems);
            if let Err(e) = self.device.queue_submit(self.queue, &[submit], in_flight) {
                self.last_error = format!("queue_submit falló: {e:?}");
                return -1;
            }

            let swapchains = [swapchain];
            let indices = [img_index];
            let present = vk::PresentInfoKHR::default()
                .wait_semaphores(&sig_sems)
                .swapchains(&swapchains)
                .image_indices(&indices);
            match self.swapchain_loader.queue_present(self.queue, &present) {
                Ok(suboptimal) => {
                    if suboptimal {
                        self.swapchain_dirty = true;
                    }
                }
                Err(vk::Result::ERROR_OUT_OF_DATE_KHR) => {
                    self.swapchain_dirty = true;
                }
                Err(vk::Result::ERROR_SURFACE_LOST_KHR) => {
                    self.destroy_surface_and_window();
                    self.swapchain_dirty = true;
                    self.current_frame = (self.current_frame + 1) % MAX_FRAMES_IN_FLIGHT;
                    return 2;
                }
                Err(e) => {
                    self.last_error = format!("queue_present falló: {e:?}");
                    return -1;
                }
            }
        }

        self.current_frame = (self.current_frame + 1) % MAX_FRAMES_IN_FLIGHT;
        0
    }
}

impl Drop for VulkanRenderer {
    fn drop(&mut self) {
        unsafe {
            let _ = self.device.device_wait_idle();
        }
        self.destroy_surface_and_window();

        let tex_ids: Vec<i32> = self.textures.keys().copied().collect();
        for tid in tex_ids {
            self.delete_texture(tid);
        }
        unsafe {
            for (pool, _) in self.descriptor_pools.drain(..) {
                self.device.destroy_descriptor_pool(pool, None);
            }
            for f in self.frames.drain(..) {
                self.device.unmap_memory(f.vertex_mem);
                self.device.destroy_buffer(f.vertex_buf, None);
                self.device.free_memory(f.vertex_mem, None);
                self.device.destroy_fence(f.in_flight, None);
                self.device.destroy_semaphore(f.image_available, None);
            }
            self.device.destroy_buffer(self.index_buf, None);
            self.device.free_memory(self.index_mem, None);
            self.device.destroy_fence(self.transfer_fence, None);
            self.device.destroy_command_pool(self.cmd_pool, None);
            self.device.destroy_pipeline(self.pipeline, None);
            self.device.destroy_pipeline_layout(self.pipeline_layout, None);
            self.device
                .destroy_descriptor_set_layout(self.descriptor_set_layout, None);
            self.device.destroy_render_pass(self.render_pass, None);
            self.device.destroy_device(None);
            self.instance.destroy_instance(None);
        }
    }
}
