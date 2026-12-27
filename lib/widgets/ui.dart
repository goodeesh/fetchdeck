import 'package:flutter/material.dart';
import 'package:fetchdeck/theme/fetchdeck_theme.dart';
import 'package:fetchdeck/theme/mono_motion.dart';
import 'package:fetchdeck/theme/mono_tokens.dart';

/// Shared MoniTune-style UI building blocks for FetchDeck screens.
/// Every colour resolves from [MonoTokens] so Material You / accent changes
/// restyle the entire app automatically.

Widget sectionTitle(BuildContext context, String title) =>
    Text(title.toUpperCase(), style: context.tokens.label);

Widget card(
  BuildContext context, {
  required Widget child,
  EdgeInsets? padding,
  Color? borderColor,
  double borderWidth = 1,
}) {
  final tokens = context.tokens;
  return Material(
    color: tokens.surface,
    clipBehavior: Clip.antiAlias,
    shape: RoundedRectangleBorder(
      borderRadius: BorderRadius.circular(FetchDeckTheme.radiusLg),
      side: BorderSide(color: borderColor ?? tokens.surfaceBorder, width: borderWidth),
    ),
    child: Padding(
      padding: padding ?? const EdgeInsets.all(18),
      child: child,
    ),
  );
}

Widget navTile(
  BuildContext context, {
  required IconData icon,
  required String title,
  String? subtitle,
  Widget? trailing,
  VoidCallback? onTap,
}) {
  final tokens = context.tokens;
  final radius = BorderRadius.circular(FetchDeckTheme.radiusLg);
  return Padding(
    padding: const EdgeInsets.only(bottom: 12),
    child: SpringPress(
      child: Material(
        color: tokens.surface,
        borderRadius: radius,
        child: InkWell(
          borderRadius: radius,
          onTap: onTap,
          child: Container(
            padding: const EdgeInsets.all(16),
            decoration: BoxDecoration(
              borderRadius: radius,
              border: Border.all(color: tokens.surfaceBorder),
            ),
            child: Row(
              children: [
                Container(
                  width: 42,
                  height: 42,
                  alignment: Alignment.center,
                  decoration: BoxDecoration(
                    color: tokens.surfaceHigh,
                    borderRadius: BorderRadius.circular(FetchDeckTheme.radiusMd),
                  ),
                  child: Icon(icon, color: tokens.primary, size: 22),
                ),
                const SizedBox(width: 14),
                Expanded(
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Text(
                        title,
                        style: tokens.headingSm.copyWith(fontWeight: FontWeight.w600),
                      ),
                      if (subtitle != null) ...[
                        const SizedBox(height: 2),
                        Text(subtitle, style: tokens.bodySm),
                      ],
                    ],
                  ),
                ),
                trailing ?? Icon(Icons.chevron_right_rounded, color: tokens.textDim),
              ],
            ),
          ),
        ),
      ),
    ),
  );
}

Widget statusBadge(BuildContext context, String label, Color color) {
  return Container(
    padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 3),
    decoration: BoxDecoration(
      color: color.withValues(alpha: 0.14),
      borderRadius: BorderRadius.circular(99),
      border: Border.all(color: color.withValues(alpha: 0.35)),
    ),
    child: Text(
      label,
      style: context.tokens.bodySm.copyWith(
        color: color,
        fontSize: 11,
        fontWeight: FontWeight.w600,
      ),
    ),
  );
}

Widget emptyState(
  BuildContext context, {
  required IconData icon,
  required String title,
  required String body,
}) {
  final tokens = context.tokens;
  return Center(
    child: Padding(
      padding: const EdgeInsets.all(32),
      child: Column(
        mainAxisSize: MainAxisSize.min,
        children: [
          Container(
            width: 72,
            height: 72,
            decoration: BoxDecoration(
              color: tokens.surfaceHigh,
              borderRadius: BorderRadius.circular(FetchDeckTheme.radiusXl),
              border: Border.all(color: tokens.surfaceBorder),
            ),
            child: Icon(icon, size: 34, color: tokens.primary),
          ),
          const SizedBox(height: 18),
          Text(title, style: tokens.headingSm, textAlign: TextAlign.center),
          const SizedBox(height: 8),
          Text(body, style: tokens.bodyMd, textAlign: TextAlign.center),
        ],
      ),
    ),
  );
}
