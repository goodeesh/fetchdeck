import 'package:flutter/material.dart';
import 'package:fetchdeck/models/download_task.dart';
import 'package:fetchdeck/theme/mono_tokens.dart';

/// Displays either a smooth per-segment map (HTTP multi-segment / HLS chunks)
/// or a clean linear bar (single-stream / torrent / indeterminate).
class SegmentedProgressBar extends StatelessWidget {
  const SegmentedProgressBar({
    super.key,
    required this.task,
    this.height = 8,
  });

  final DownloadTask task;
  final double height;

  @override
  Widget build(BuildContext context) {
    final tokens = context.tokens;
    final radius = BorderRadius.circular(height / 2);

    if (task.status == 'COMPLETED') {
      return ClipRRect(
        borderRadius: radius,
        child: Container(height: height, color: tokens.success),
      );
    }

    if (task.status == 'MERGING' || task.status == 'PROBING') {
      return ClipRRect(
        borderRadius: radius,
        child: LinearProgressIndicator(
          minHeight: height,
          color: tokens.accent,
          backgroundColor: tokens.surfaceAccent,
        ),
      );
    }

    final segs = task.segments;
    if (segs.length >= 2 && segs.length <= 64 && task.kind != 'TORRENT') {
      final totalSpan = task.kind == 'HLS'
          ? segs.length.toDouble()
          : (task.totalBytes > 0 ? task.totalBytes.toDouble() : 0.0);

      if (totalSpan > 0) {
        return ClipRRect(
          borderRadius: radius,
          child: SizedBox(
            height: height,
            width: double.infinity,
            child: CustomPaint(
              painter: _SegmentsPainter(
                segments: segs,
                kind: task.kind,
                totalSpan: totalSpan,
                trackColor: tokens.surfaceAccent,
                activeColor: task.status == 'FAILED' ? tokens.danger : tokens.primary,
                doneColor: task.status == 'FAILED' ? tokens.danger : tokens.primary,
                pausedColor: tokens.textMuted,
                isPaused: task.status == 'PAUSED' || task.status == 'WAITING_NETWORK',
              ),
            ),
          ),
        );
      }
    }

    final fraction = task.status == 'FAILED'
        ? (task.progressFraction ?? 0.0)
        : task.progressFraction;
    return ClipRRect(
      borderRadius: radius,
      child: LinearProgressIndicator(
        value: fraction,
        minHeight: height,
        color: task.status == 'FAILED'
            ? tokens.danger
            : (task.status == 'PAUSED' || task.status == 'WAITING_NETWORK')
                ? tokens.textMuted
                : tokens.primary,
        backgroundColor: tokens.surfaceAccent,
      ),
    );
  }
}

class _SegmentsPainter extends CustomPainter {
  _SegmentsPainter({
    required this.segments,
    required this.kind,
    required this.totalSpan,
    required this.trackColor,
    required this.activeColor,
    required this.doneColor,
    required this.pausedColor,
    required this.isPaused,
  });

  final List<DownloadSegment> segments;
  final String kind;
  final double totalSpan;
  final Color trackColor;
  final Color activeColor;
  final Color doneColor;
  final Color pausedColor;
  final bool isPaused;

  @override
  void paint(Canvas canvas, Size size) {
    final trackPaint = Paint()..color = trackColor;
    canvas.drawRect(Offset.zero & size, trackPaint);

    final fillPaint = Paint()..color = isPaused ? pausedColor : activeColor;
    final donePaint = Paint()..color = isPaused ? pausedColor : doneColor;

    if (kind == 'HLS') {
      final w = size.width / totalSpan;
      for (final seg in segments) {
        if (seg.state == 'DONE' || seg.current > seg.start) {
          canvas.drawRect(
            Rect.fromLTWH(seg.index * w, 0, (w - 0.8).clamp(1.0, size.width), size.height),
            donePaint,
          );
        } else if (seg.state == 'RUNNING') {
          canvas.drawRect(
            Rect.fromLTWH(seg.index * w, 0, (w - 0.8).clamp(1.0, size.width), size.height),
            Paint()..color = activeColor.withValues(alpha: 0.45),
          );
        }
      }
      return;
    }

    for (final seg in segments) {
      final left = (seg.start / totalSpan) * size.width;
      final segLen = (seg.end - seg.start + 1).clamp(0, totalSpan.toInt());
      final doneLen = (seg.current - seg.start).clamp(0, segLen);
      final width = (doneLen / totalSpan) * size.width;
      if (width > 0.5) {
        canvas.drawRect(
          Rect.fromLTWH(left, 0, width, size.height),
          seg.state == 'DONE' ? donePaint : fillPaint,
        );
      }
    }
  }

  @override
  bool shouldRepaint(covariant _SegmentsPainter old) =>
      old.segments != segments || old.isPaused != isPaused || old.activeColor != activeColor;
}
