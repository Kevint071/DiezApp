import 'package:flutter/cupertino.dart' show DefaultCupertinoLocalizations;
import 'package:flutter/material.dart';
import 'package:flutter_quill/flutter_quill.dart';

/// flutter_quill still draws with the SDK's Material, which a Flet app (built
/// on `material_ui`) does not provide: without this its copy menu fails and
/// its colours fall back to the default light theme.
///
/// Drop it once flutter_quill moves to `material_ui`.
class SdkMaterial extends StatelessWidget {
  const SdkMaterial({
    super.key,
    required this.brightness,
    required this.accent,
    required this.surface,
    required this.child,
  });

  final Brightness brightness;
  final Color accent;
  final Color surface;
  final Widget child;

  @override
  Widget build(BuildContext context) {
    return Localizations.override(
      context: context,
      delegates: const [
        DefaultMaterialLocalizations.delegate,
        DefaultCupertinoLocalizations.delegate,
        FlutterQuillLocalizations.delegate,
      ],
      child: Theme(
        data: ThemeData(
          colorScheme:
              ColorScheme.fromSeed(seedColor: accent, brightness: brightness)
                  .copyWith(primary: accent, surface: surface),
        ),
        child: Material(type: MaterialType.transparency, child: child),
      ),
    );
  }
}
