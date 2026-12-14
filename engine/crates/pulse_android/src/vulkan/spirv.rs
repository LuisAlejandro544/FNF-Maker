//! Archivo: engine/crates/pulse_android/src/vulkan/spirv.rs
//! Propósito: Generador determinista de shaders SPIR-V 1.0 en Rust puro para el pipeline 2D Vulkan 1.1
//! (sin depender de compiladores C++ en runtime como `shaderc` o `glslang`).
//! Produce los módulos de vértices (`aPos`, `aUv`, `aColor`, PushConstant `vec4`) y fragmentos
//! (`sampler2D` en `set = 0, binding = 0`, alfa premultiplicada) idénticos al pipeline GLES.

const SPIRV_MAGIC: u32 = 0x0723_0203;
const SPIRV_VERSION_1_0: u32 = 0x0001_0000;
const SPIRV_GENERATOR_FUNKY: u32 = 0x4641_0001;

// Opcodes oficiales Khronos SPIR-V 1.0
const OP_MEMORY_MODEL: u16 = 14;
const OP_ENTRY_POINT: u16 = 15;
const OP_EXECUTION_MODE: u16 = 16;
const OP_CAPABILITY: u16 = 17;
const OP_TYPE_VOID: u16 = 19;
const OP_TYPE_INT: u16 = 21;
const OP_TYPE_FLOAT: u16 = 22;
const OP_TYPE_VECTOR: u16 = 23;
const OP_TYPE_IMAGE: u16 = 25;
const OP_TYPE_SAMPLED_IMAGE: u16 = 27;
const OP_TYPE_STRUCT: u16 = 30;
const OP_TYPE_POINTER: u16 = 32;
const OP_TYPE_FUNCTION: u16 = 33;
const OP_CONSTANT: u16 = 43;
const OP_FUNCTION: u16 = 54;
const OP_FUNCTION_END: u16 = 56;
const OP_VARIABLE: u16 = 59;
const OP_LOAD: u16 = 61;
const OP_STORE: u16 = 62;
const OP_ACCESS_CHAIN: u16 = 65;
const OP_DECORATE: u16 = 71;
const OP_MEMBER_DECORATE: u16 = 72;
const OP_COMPOSITE_CONSTRUCT: u16 = 80;
const OP_COMPOSITE_EXTRACT: u16 = 81;
const OP_IMAGE_SAMPLE_IMPLICIT_LOD: u16 = 87;
const OP_F_ADD: u16 = 129;
const OP_F_MUL: u16 = 133;
const OP_RETURN: u16 = 253;
const OP_LABEL: u16 = 248;

// Enumeraciones SPIR-V
const CAPABILITY_SHADER: u32 = 1;
const ADDRESSING_LOGICAL: u32 = 0;
const MEMORY_GLSL450: u32 = 1;
const EXEC_MODEL_VERTEX: u32 = 0;
const EXEC_MODEL_FRAGMENT: u32 = 4;
const EXEC_MODE_ORIGIN_UPPER_LEFT: u32 = 7;

const STORAGE_UNIFORM_CONSTANT: u32 = 0;
const STORAGE_INPUT: u32 = 1;
const STORAGE_OUTPUT: u32 = 3;
const STORAGE_PUSH_CONSTANT: u32 = 9;

const DEC_BLOCK: u32 = 2;
const DEC_BUILT_IN: u32 = 11;
const DEC_LOCATION: u32 = 30;
const DEC_BINDING: u32 = 33;
const DEC_DESCRIPTOR_SET: u32 = 34;
const DEC_OFFSET: u32 = 35;

const BUILT_IN_POSITION: u32 = 0;
const DIM_2D: u32 = 1;
const IMAGE_FORMAT_UNKNOWN: u32 = 0;

struct SpvBuilder {
    words: Vec<u32>,
    next_id: u32,
}

impl SpvBuilder {
    fn new() -> Self {
        Self {
            words: vec![SPIRV_MAGIC, SPIRV_VERSION_1_0, SPIRV_GENERATOR_FUNKY, 0, 0],
            next_id: 1,
        }
    }

    fn alloc_id(&mut self) -> u32 {
        let id = self.next_id;
        self.next_id += 1;
        id
    }

    fn emit(&mut self, opcode: u16, operands: &[u32]) {
        let word_count = (1 + operands.len()) as u32;
        self.words.push((word_count << 16) | (opcode as u32));
        self.words.extend_from_slice(operands);
    }

    fn finish(mut self) -> Vec<u32> {
        self.words[3] = self.next_id;
        self.words
    }
}

/// Construye el shader de vértices 2D SPIR-V 1.0:
/// - `in(0) vec2 aPos`, `in(1) vec2 aUv`, `in(2) vec4 aColor`
/// - `push_constant { vec4 scaleOffset; }` (`xy = 2/W, 2/H`, `zw = -1, -1`)
/// - `out(0) vec2 vUv`, `out(1) vec4 vColor`, `gl_Position`
pub fn build_quad_vertex_spirv() -> Vec<u32> {
    let mut b = SpvBuilder::new();

    // IDs reservados en orden limpio
    let id_main = b.alloc_id();
    let id_void = b.alloc_id();
    let id_fn_void = b.alloc_id();
    let id_f32 = b.alloc_id();
    let id_i32 = b.alloc_id();
    let id_c_i32_0 = b.alloc_id();
    let id_c_f32_0 = b.alloc_id();
    let id_c_f32_1 = b.alloc_id();
    let id_v2f32 = b.alloc_id();
    let id_v4f32 = b.alloc_id();
    let id_per_vertex_struct = b.alloc_id();
    let id_ptr_out_per_vertex = b.alloc_id();
    let id_gl_per_vertex = b.alloc_id();
    let id_ptr_out_v4f32 = b.alloc_id();
    let id_ptr_in_v2f32 = b.alloc_id();
    let id_ptr_in_v4f32 = b.alloc_id();
    let id_ptr_out_v2f32 = b.alloc_id();
    let id_pc_struct = b.alloc_id();
    let id_ptr_pc_struct = b.alloc_id();
    let id_ptr_pc_v4f32 = b.alloc_id();
    let id_pc_var = b.alloc_id();
    let id_a_pos = b.alloc_id();
    let id_a_uv = b.alloc_id();
    let id_a_color = b.alloc_id();
    let id_v_uv = b.alloc_id();
    let id_v_color = b.alloc_id();

    let id_label = b.alloc_id();
    let id_pos_val = b.alloc_id();
    let id_px = b.alloc_id();
    let id_py = b.alloc_id();
    let id_pc_ptr = b.alloc_id();
    let id_pc_val = b.alloc_id();
    let id_sx = b.alloc_id();
    let id_sy = b.alloc_id();
    let id_ox = b.alloc_id();
    let id_oy = b.alloc_id();
    let id_mx = b.alloc_id();
    let id_cx = b.alloc_id();
    let id_my = b.alloc_id();
    let id_cy = b.alloc_id();
    let id_clip_pos = b.alloc_id();
    let id_out_pos_ptr = b.alloc_id();
    let id_uv_val = b.alloc_id();
    let id_col_val = b.alloc_id();

    // 1. Capabilities y modelo de memoria
    b.emit(OP_CAPABILITY, &[CAPABILITY_SHADER]);
    b.emit(OP_MEMORY_MODEL, &[ADDRESSING_LOGICAL, MEMORY_GLSL450]);

    // 2. Entry point ("main" en UTF-8 LE + NUL = [0x6E69616D, 0x00000000])
    b.emit(
        OP_ENTRY_POINT,
        &[
            EXEC_MODEL_VERTEX,
            id_main,
            0x6E69_616D,
            0x0000_0000,
            id_gl_per_vertex,
            id_a_pos,
            id_a_uv,
            id_a_color,
            id_v_uv,
            id_v_color,
        ],
    );

    // 3. Anotaciones
    b.emit(
        OP_MEMBER_DECORATE,
        &[id_per_vertex_struct, 0, DEC_BUILT_IN, BUILT_IN_POSITION],
    );
    b.emit(OP_DECORATE, &[id_per_vertex_struct, DEC_BLOCK]);
    b.emit(OP_DECORATE, &[id_pc_struct, DEC_BLOCK]);
    b.emit(OP_MEMBER_DECORATE, &[id_pc_struct, 0, DEC_OFFSET, 0]);
    b.emit(OP_DECORATE, &[id_a_pos, DEC_LOCATION, 0]);
    b.emit(OP_DECORATE, &[id_a_uv, DEC_LOCATION, 1]);
    b.emit(OP_DECORATE, &[id_a_color, DEC_LOCATION, 2]);
    b.emit(OP_DECORATE, &[id_v_uv, DEC_LOCATION, 0]);
    b.emit(OP_DECORATE, &[id_v_color, DEC_LOCATION, 1]);

    // 4. Tipos, constantes y variables globales
    b.emit(OP_TYPE_VOID, &[id_void]);
    b.emit(OP_TYPE_FUNCTION, &[id_fn_void, id_void]);
    b.emit(OP_TYPE_FLOAT, &[id_f32, 32]);
    b.emit(OP_TYPE_INT, &[id_i32, 32, 1]);
    b.emit(OP_CONSTANT, &[id_i32, id_c_i32_0, 0]);
    b.emit(OP_CONSTANT, &[id_f32, id_c_f32_0, 0.0_f32.to_bits()]);
    b.emit(OP_CONSTANT, &[id_f32, id_c_f32_1, 1.0_f32.to_bits()]);
    b.emit(OP_TYPE_VECTOR, &[id_v2f32, id_f32, 2]);
    b.emit(OP_TYPE_VECTOR, &[id_v4f32, id_f32, 4]);
    b.emit(OP_TYPE_STRUCT, &[id_per_vertex_struct, id_v4f32]);
    b.emit(
        OP_TYPE_POINTER,
        &[id_ptr_out_per_vertex, STORAGE_OUTPUT, id_per_vertex_struct],
    );
    b.emit(OP_VARIABLE, &[id_ptr_out_per_vertex, id_gl_per_vertex, STORAGE_OUTPUT]);
    b.emit(OP_TYPE_POINTER, &[id_ptr_out_v4f32, STORAGE_OUTPUT, id_v4f32]);
    b.emit(OP_TYPE_POINTER, &[id_ptr_in_v2f32, STORAGE_INPUT, id_v2f32]);
    b.emit(OP_TYPE_POINTER, &[id_ptr_in_v4f32, STORAGE_INPUT, id_v4f32]);
    b.emit(OP_TYPE_POINTER, &[id_ptr_out_v2f32, STORAGE_OUTPUT, id_v2f32]);
    b.emit(OP_TYPE_STRUCT, &[id_pc_struct, id_v4f32]);
    b.emit(
        OP_TYPE_POINTER,
        &[id_ptr_pc_struct, STORAGE_PUSH_CONSTANT, id_pc_struct],
    );
    b.emit(
        OP_TYPE_POINTER,
        &[id_ptr_pc_v4f32, STORAGE_PUSH_CONSTANT, id_v4f32],
    );
    b.emit(OP_VARIABLE, &[id_ptr_pc_struct, id_pc_var, STORAGE_PUSH_CONSTANT]);
    b.emit(OP_VARIABLE, &[id_ptr_in_v2f32, id_a_pos, STORAGE_INPUT]);
    b.emit(OP_VARIABLE, &[id_ptr_in_v2f32, id_a_uv, STORAGE_INPUT]);
    b.emit(OP_VARIABLE, &[id_ptr_in_v4f32, id_a_color, STORAGE_INPUT]);
    b.emit(OP_VARIABLE, &[id_ptr_out_v2f32, id_v_uv, STORAGE_OUTPUT]);
    b.emit(OP_VARIABLE, &[id_ptr_out_v4f32, id_v_color, STORAGE_OUTPUT]);

    // 5. Función `main()`
    b.emit(OP_FUNCTION, &[id_void, id_main, 0, id_fn_void]);
    b.emit(OP_LABEL, &[id_label]);
    b.emit(OP_LOAD, &[id_v2f32, id_pos_val, id_a_pos]);
    b.emit(OP_COMPOSITE_EXTRACT, &[id_f32, id_px, id_pos_val, 0]);
    b.emit(OP_COMPOSITE_EXTRACT, &[id_f32, id_py, id_pos_val, 1]);
    b.emit(OP_ACCESS_CHAIN, &[id_ptr_pc_v4f32, id_pc_ptr, id_pc_var, id_c_i32_0]);
    b.emit(OP_LOAD, &[id_v4f32, id_pc_val, id_pc_ptr]);
    b.emit(OP_COMPOSITE_EXTRACT, &[id_f32, id_sx, id_pc_val, 0]);
    b.emit(OP_COMPOSITE_EXTRACT, &[id_f32, id_sy, id_pc_val, 1]);
    b.emit(OP_COMPOSITE_EXTRACT, &[id_f32, id_ox, id_pc_val, 2]);
    b.emit(OP_COMPOSITE_EXTRACT, &[id_f32, id_oy, id_pc_val, 3]);
    b.emit(OP_F_MUL, &[id_f32, id_mx, id_px, id_sx]);
    b.emit(OP_F_ADD, &[id_f32, id_cx, id_mx, id_ox]);
    b.emit(OP_F_MUL, &[id_f32, id_my, id_py, id_sy]);
    b.emit(OP_F_ADD, &[id_f32, id_cy, id_my, id_oy]);
    b.emit(
        OP_COMPOSITE_CONSTRUCT,
        &[id_v4f32, id_clip_pos, id_cx, id_cy, id_c_f32_0, id_c_f32_1],
    );
    b.emit(
        OP_ACCESS_CHAIN,
        &[id_ptr_out_v4f32, id_out_pos_ptr, id_gl_per_vertex, id_c_i32_0],
    );
    b.emit(OP_STORE, &[id_out_pos_ptr, id_clip_pos]);
    b.emit(OP_LOAD, &[id_v2f32, id_uv_val, id_a_uv]);
    b.emit(OP_STORE, &[id_v_uv, id_uv_val]);
    b.emit(OP_LOAD, &[id_v4f32, id_col_val, id_a_color]);
    b.emit(OP_STORE, &[id_v_color, id_col_val]);
    b.emit(OP_RETURN, &[]);
    b.emit(OP_FUNCTION_END, &[]);

    b.finish()
}

/// Construye el shader de fragmentos 2D SPIR-V 1.0:
/// `fragColor = texture(uTex, vUv) * vColor;`
pub fn build_quad_fragment_spirv() -> Vec<u32> {
    let mut b = SpvBuilder::new();

    let id_main = b.alloc_id();
    let id_void = b.alloc_id();
    let id_fn_void = b.alloc_id();
    let id_f32 = b.alloc_id();
    let id_v2f32 = b.alloc_id();
    let id_v4f32 = b.alloc_id();
    let id_img2d = b.alloc_id();
    let id_sampled_img = b.alloc_id();
    let id_ptr_uc_sampled = b.alloc_id();
    let id_ptr_in_v2f32 = b.alloc_id();
    let id_ptr_in_v4f32 = b.alloc_id();
    let id_ptr_out_v4f32 = b.alloc_id();
    let id_u_tex = b.alloc_id();
    let id_v_uv = b.alloc_id();
    let id_v_color = b.alloc_id();
    let id_frag_color = b.alloc_id();

    let id_label = b.alloc_id();
    let id_tex_val = b.alloc_id();
    let id_uv_val = b.alloc_id();
    let id_sampled_val = b.alloc_id();
    let id_col_val = b.alloc_id();
    let id_out_val = b.alloc_id();

    b.emit(OP_CAPABILITY, &[CAPABILITY_SHADER]);
    b.emit(OP_MEMORY_MODEL, &[ADDRESSING_LOGICAL, MEMORY_GLSL450]);
    b.emit(
        OP_ENTRY_POINT,
        &[
            EXEC_MODEL_FRAGMENT,
            id_main,
            0x6E69_616D,
            0x0000_0000,
            id_v_uv,
            id_v_color,
            id_frag_color,
        ],
    );
    b.emit(OP_EXECUTION_MODE, &[id_main, EXEC_MODE_ORIGIN_UPPER_LEFT]);

    b.emit(OP_DECORATE, &[id_u_tex, DEC_DESCRIPTOR_SET, 0]);
    b.emit(OP_DECORATE, &[id_u_tex, DEC_BINDING, 0]);
    b.emit(OP_DECORATE, &[id_v_uv, DEC_LOCATION, 0]);
    b.emit(OP_DECORATE, &[id_v_color, DEC_LOCATION, 1]);
    b.emit(OP_DECORATE, &[id_frag_color, DEC_LOCATION, 0]);

    b.emit(OP_TYPE_VOID, &[id_void]);
    b.emit(OP_TYPE_FUNCTION, &[id_fn_void, id_void]);
    b.emit(OP_TYPE_FLOAT, &[id_f32, 32]);
    b.emit(OP_TYPE_VECTOR, &[id_v2f32, id_f32, 2]);
    b.emit(OP_TYPE_VECTOR, &[id_v4f32, id_f32, 4]);
    b.emit(
        OP_TYPE_IMAGE,
        &[id_img2d, id_f32, DIM_2D, 0, 0, 0, 1, IMAGE_FORMAT_UNKNOWN],
    );
    b.emit(OP_TYPE_SAMPLED_IMAGE, &[id_sampled_img, id_img2d]);
    b.emit(
        OP_TYPE_POINTER,
        &[id_ptr_uc_sampled, STORAGE_UNIFORM_CONSTANT, id_sampled_img],
    );
    b.emit(OP_TYPE_POINTER, &[id_ptr_in_v2f32, STORAGE_INPUT, id_v2f32]);
    b.emit(OP_TYPE_POINTER, &[id_ptr_in_v4f32, STORAGE_INPUT, id_v4f32]);
    b.emit(OP_TYPE_POINTER, &[id_ptr_out_v4f32, STORAGE_OUTPUT, id_v4f32]);

    b.emit(
        OP_VARIABLE,
        &[id_ptr_uc_sampled, id_u_tex, STORAGE_UNIFORM_CONSTANT],
    );
    b.emit(OP_VARIABLE, &[id_ptr_in_v2f32, id_v_uv, STORAGE_INPUT]);
    b.emit(OP_VARIABLE, &[id_ptr_in_v4f32, id_v_color, STORAGE_INPUT]);
    b.emit(OP_VARIABLE, &[id_ptr_out_v4f32, id_frag_color, STORAGE_OUTPUT]);

    b.emit(OP_FUNCTION, &[id_void, id_main, 0, id_fn_void]);
    b.emit(OP_LABEL, &[id_label]);
    b.emit(OP_LOAD, &[id_sampled_img, id_tex_val, id_u_tex]);
    b.emit(OP_LOAD, &[id_v2f32, id_uv_val, id_v_uv]);
    b.emit(
        OP_IMAGE_SAMPLE_IMPLICIT_LOD,
        &[id_v4f32, id_sampled_val, id_tex_val, id_uv_val],
    );
    b.emit(OP_LOAD, &[id_v4f32, id_col_val, id_v_color]);
    b.emit(OP_F_MUL, &[id_v4f32, id_out_val, id_sampled_val, id_col_val]);
    b.emit(OP_STORE, &[id_frag_color, id_out_val]);
    b.emit(OP_RETURN, &[]);
    b.emit(OP_FUNCTION_END, &[]);

    b.finish()
}

/// Validador estructural del flujo de palabras SPIR-V 1.0 generado (usado en tests).
pub fn validate_spirv_stream(words: &[u32]) -> Result<(), String> {
    if words.len() < 5 {
        return Err("SPIR-V demasiado corto".to_string());
    }
    if words[0] != SPIRV_MAGIC {
        return Err(format!("Magic SPIR-V inválido: 0x{:08x}", words[0]));
    }
    if words[1] != SPIRV_VERSION_1_0 {
        return Err(format!("Versión SPIR-V inesperada: 0x{:08x}", words[1]));
    }
    let bound = words[3];
    if bound < 2 {
        return Err("Bound de IDs inválido".to_string());
    }
    let mut cursor = 5usize;
    let mut fn_depth = 0i32;
    let mut seen_entry = false;
    while cursor < words.len() {
        let header = words[cursor];
        let count = (header >> 16) as usize;
        let opcode = (header & 0xFFFF) as u16;
        if count == 0 || cursor + count > words.len() {
            return Err(format!("Longitud de instrucción inválida en palabra {cursor}"));
        }
        let expected_words: Option<usize> = match opcode {
            OP_CAPABILITY => Some(2),
            OP_MEMORY_MODEL => Some(3),
            OP_TYPE_VOID => Some(2),
            OP_TYPE_FLOAT => Some(3),
            OP_TYPE_INT => Some(4),
            OP_TYPE_VECTOR => Some(4),
            OP_TYPE_IMAGE => Some(9),
            OP_TYPE_SAMPLED_IMAGE => Some(3),
            OP_TYPE_POINTER => Some(4),
            OP_FUNCTION => Some(5),
            OP_FUNCTION_END => Some(1),
            OP_VARIABLE => Some(4),
            OP_LOAD => Some(4),
            OP_STORE => Some(3),
            OP_IMAGE_SAMPLE_IMPLICIT_LOD => Some(5),
            OP_F_ADD | OP_F_MUL => Some(5),
            OP_LABEL => Some(2),
            OP_RETURN => Some(1),
            127 => return Err("Opcode 127 (OpFNegate) inesperado en shader 2D".to_string()),
            _ => None,
        };
        if let Some(exp) = expected_words {
            if count != exp {
                return Err(format!(
                    "Opcode {opcode} esperaba {exp} palabras y recibió {count} en {cursor}"
                ));
            }
        }
        match opcode {
            OP_ENTRY_POINT => seen_entry = true,
            OP_FUNCTION => fn_depth += 1,
            OP_FUNCTION_END => fn_depth -= 1,
            _ => {}
        }
        cursor += count;
    }
    if !seen_entry || fn_depth != 0 {
        return Err("Falta OpEntryPoint o bloques OpFunction desequilibrados".to_string());
    }
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn vertex_and_fragment_spirv_streams_are_structurally_valid() {
        let vs = build_quad_vertex_spirv();
        let fs = build_quad_fragment_spirv();
        validate_spirv_stream(&vs).expect("Vertex SPIR-V válido");
        validate_spirv_stream(&fs).expect("Fragment SPIR-V válido");
        assert!(
            vs.iter().any(|&w| (w & 0xFFFF) as u16 == OP_F_MUL && (w >> 16) == 5),
            "Vertex SPIR-V debe usar OpFMul (133) de 5 palabras"
        );
        assert!(
            fs.iter().any(|&w| (w & 0xFFFF) as u16 == OP_F_MUL && (w >> 16) == 5),
            "Fragment SPIR-V debe usar OpFMul (133) de 5 palabras"
        );
    }
}
