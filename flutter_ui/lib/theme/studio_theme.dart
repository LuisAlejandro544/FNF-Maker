// Archivo: flutter_ui/lib/theme/studio_theme.dart
// Propósito: Paleta oscura hardware-studio y estilos Material 3 para la vista Flutter
// embebida de Mezclador de Audio, Semanas Multi-Canción y Escenas, manteniendo coherencia
// visual exacta con la interfaz nativa de FunkyAnvil Mobile.

import 'package:material_ui/material_ui.dart';

abstract final class StudioColors {
  static const Color bgCanvas = Color(0xFF0A0B10);
  static const Color bgCard = Color(0xFF12151F);
  static const Color bgCardElevated = Color(0xFF171C28);
  static const Color bgWell = Color(0xFF0C1018);
  static const Color borderSubtle = Color(0xFF232A3B);
  static const Color borderStrong = Color(0xFF2E384D);

  static const Color emerald = Color(0xFF10B981);
  static const Color emeraldBright = Color(0xFF34D399);
  static const Color emeraldDeep = Color(0xFF064E3B);

  static const Color orange = Color(0xFFF97316);
  static const Color orangeSoft = Color(0xFFFB923C);
  static const Color amber = Color(0xFFF59E0B);
  static const Color rose = Color(0xFFF43F5E);
  static const Color cyan = Color(0xFF06B6D4);

  static const Color textPrimary = Color(0xFFF1F5F9);
  static const Color textSecondary = Color(0xFF94A3B8);
  static const Color textMuted = Color(0xFF64748B);
}

ThemeData buildStudioTheme() {
  final base = ThemeData.dark(useMaterial3: true);
  return base.copyWith(
    scaffoldBackgroundColor: StudioColors.bgCanvas,
    colorScheme: const ColorScheme.dark(
      primary: StudioColors.emerald,
      onPrimary: Color(0xFF03150E),
      secondary: StudioColors.orange,
      onSecondary: Color(0xFF1E0D02),
      surface: StudioColors.bgCard,
      onSurface: StudioColors.textPrimary,
      error: StudioColors.rose,
    ),
    cardColor: StudioColors.bgCard,
    dividerColor: StudioColors.borderSubtle,
    dialogTheme: DialogThemeData(
      backgroundColor: StudioColors.bgCardElevated,
      shape: RoundedRectangleBorder(
        borderRadius: BorderRadius.circular(18),
        side: const BorderSide(color: StudioColors.borderStrong),
      ),
    ),
  );
}
