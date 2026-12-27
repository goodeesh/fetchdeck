import 'package:flutter/material.dart';
import 'package:provider/provider.dart';
import 'package:fetchdeck/l10n/l10n.dart';
import 'package:fetchdeck/models/download_task.dart';
import 'package:fetchdeck/services/download_bridge.dart';
import 'package:fetchdeck/state/downloads_state.dart';
import 'package:fetchdeck/theme/mono_tokens.dart';
import 'package:fetchdeck/widgets/progress_bars.dart';
import 'package:fetchdeck/widgets/ui.dart';

class DownloadDetailScreen extends StatefulWidget {
  const DownloadDetailScreen({super.key, required this.downloadId});

  final String downloadId;

  @override
  State<DownloadDetailScreen> createState() => _DownloadDetailScreenState();
}

class _DownloadDetailScreenState extends State<DownloadDetailScreen> {
  String _checksumAlg = 'SHA-256';
  String? _checksumResult;
  bool _hashing = false;

  Future<void> _computeChecksum() async {
    setState(() {
      _hashing = true;
      _checksumResult = null;
    });
    try {
      final hex = await DownloadBridge.verifyChecksum(widget.downloadId, _checksumAlg);
      if (mounted) setState(() => _checksumResult = hex);
    } catch (e) {
      if (mounted) {
        ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text(e.toString())));
      }
    } finally {
      if (mounted) setState(() => _hashing = false);
    }
  }

  Future<void> _editUrl(DownloadTask task) async {
    final ctrl = TextEditingController(text: task.url);
    final l10n = context.l10n;
    final state = context.read<DownloadsState>();
    final updated = await showDialog<String>(
      context: context,
      builder: (ctx) => AlertDialog(
        title: Text(l10n.detailUpdateUrl),
        content: TextField(
          controller: ctrl,
          maxLines: 3,
          minLines: 1,
          decoration: InputDecoration(helperText: l10n.detailUpdateUrlHint),
        ),
        actions: [
          TextButton(onPressed: () => Navigator.pop(ctx), child: Text(l10n.cancel)),
          FilledButton(
            onPressed: () => Navigator.pop(ctx, ctrl.text.trim()),
            child: Text(l10n.detailSave),
          ),
        ],
      ),
    );
    if (updated != null && updated.isNotEmpty) {
      await state.updateSourceUrl(task.id, updated);
    }
  }

  @override
  Widget build(BuildContext context) {
    final l10n = context.l10n;
    final tokens = context.tokens;
    final state = context.watch<DownloadsState>();
    final task = state.byId(widget.downloadId);

    if (task == null) {
      return Scaffold(
        appBar: AppBar(title: Text(l10n.detailTitle)),
        body: Center(child: Text(l10n.statusCancelled)),
      );
    }

    final pct = task.progressFraction != null
        ? '${(task.progressFraction! * 100).toStringAsFixed(1)}%'
        : '—';

    return Scaffold(
      appBar: AppBar(
        title: Text(l10n.detailTitle),
        actions: [
          IconButton(
            tooltip: l10n.delete,
            icon: const Icon(Icons.delete_outline_rounded),
            onPressed: () async {
              await state.cancel(task.id, deleteFile: false);
              if (context.mounted) Navigator.pop(context);
            },
          ),
        ],
      ),
      body: ListView(
        padding: const EdgeInsets.fromLTRB(20, 8, 20, 32),
        children: [
          card(
            context,
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(task.fileName, style: tokens.headingSm),
                const SizedBox(height: 8),
                Wrap(
                  spacing: 8,
                  runSpacing: 6,
                  children: [
                    statusBadge(context, task.kind, tokens.primary),
                    statusBadge(
                      context,
                      task.status,
                      task.isCompleted
                          ? tokens.success
                          : task.status == 'FAILED'
                              ? tokens.danger
                              : tokens.accent,
                    ),
                  ],
                ),
                const SizedBox(height: 16),
                SegmentedProgressBar(task: task, height: 10),
                const SizedBox(height: 10),
                Row(
                  children: [
                    Text('$pct · ${formatBytes(task.downloadedBytes)} / ${formatBytes(task.totalBytes)}',
                        style: tokens.bodySm),
                    const Spacer(),
                    if (task.isRunning) Text(formatSpeed(task.speedBps), style: tokens.mono),
                  ],
                ),
                if (task.errorMessage != null && task.errorMessage!.isNotEmpty) ...[
                  const SizedBox(height: 12),
                  Text(task.errorMessage!, style: tokens.bodySm.copyWith(color: tokens.danger)),
                ],
                const SizedBox(height: 16),
                Wrap(
                  spacing: 10,
                  runSpacing: 8,
                  children: [
                    if (task.isCompleted)
                      FilledButton.icon(
                        icon: const Icon(Icons.open_in_new_rounded, size: 18),
                        label: Text(l10n.openFile),
                        onPressed: () => DownloadBridge.openCompletedFile(task.id),
                      )
                    else if (task.isRunning || task.status == 'QUEUED')
                      OutlinedButton.icon(
                        icon: const Icon(Icons.pause_rounded, size: 18),
                        label: Text(l10n.pause),
                        onPressed: () => state.pause(task.id),
                      )
                    else
                      FilledButton.icon(
                        icon: const Icon(Icons.play_arrow_rounded, size: 18),
                        label: Text(task.status == 'FAILED' ? l10n.retry : l10n.resume),
                        onPressed: () => state.resume(task.id),
                      ),
                    if (!task.isCompleted && task.kind != 'TORRENT')
                      OutlinedButton.icon(
                        icon: const Icon(Icons.link_rounded, size: 18),
                        label: Text(l10n.detailUpdateUrl),
                        onPressed: () => _editUrl(task),
                      ),
                  ],
                ),
              ],
            ),
          ),
          const SizedBox(height: 20),
          sectionTitle(context, l10n.detailTransfer),
          const SizedBox(height: 8),
          card(
            context,
            child: Column(
              children: [
                _kv(context, 'Speed', formatSpeed(task.speedBps)),
                if (task.kind == 'TORRENT') ...[
                  _kv(context, 'Upload', formatSpeed(task.uploadSpeedBps)),
                  _kv(context, 'Peers / Seeds', '${task.peers ?? 0} / ${task.seeds ?? 0}'),
                ],
                _kv(context, 'ETA', formatEta(task.etaSeconds)),
                _kv(context, 'Connections', '${task.connectionsActive} / ${task.maxConnections}'),
                _kv(context, 'Wi-Fi only', task.wifiOnly ? 'Yes' : 'No'),
              ],
            ),
          ),
          if (task.segments.isNotEmpty && task.kind != 'TORRENT') ...[
            const SizedBox(height: 20),
            sectionTitle(context, '${l10n.detailSegments} (${task.segments.length})'),
            const SizedBox(height: 8),
            card(
              context,
              child: Column(
                children: task.segments.take(16).map((s) {
                  return Padding(
                    padding: const EdgeInsets.symmetric(vertical: 4),
                    child: Row(
                      children: [
                        Text('#${s.index}', style: tokens.mono.copyWith(color: tokens.textMuted)),
                        const SizedBox(width: 10),
                        Expanded(
                          child: Text(
                            task.kind == 'HLS'
                                ? s.state
                                : '${formatBytes((s.current - s.start).clamp(0, s.end - s.start + 1))} / ${formatBytes(s.end - s.start + 1)}',
                            style: tokens.mono,
                          ),
                        ),
                        statusBadge(
                          context,
                          s.state,
                          s.state == 'DONE'
                              ? tokens.success
                              : s.state == 'FAILED'
                                  ? tokens.danger
                                  : tokens.primary,
                        ),
                      ],
                    ),
                  );
                }).toList(),
              ),
            ),
          ],
          const SizedBox(height: 20),
          sectionTitle(context, l10n.detailSource),
          const SizedBox(height: 8),
          card(
            context,
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                SelectableText(task.url, style: tokens.mono),
                if (task.infoHash != null) ...[
                  const SizedBox(height: 8),
                  SelectableText('InfoHash: ${task.infoHash}', style: tokens.mono),
                ],
                if (task.outputUri != null) ...[
                  const SizedBox(height: 8),
                  SelectableText('Saved: ${task.outputUri}', style: tokens.mono),
                ],
              ],
            ),
          ),
          if (task.isCompleted) ...[
            const SizedBox(height: 20),
            sectionTitle(context, l10n.detailChecksum),
            const SizedBox(height: 8),
            card(
              context,
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Row(
                    children: [
                      DropdownButton<String>(
                        value: _checksumAlg,
                        items: const ['MD5', 'SHA-1', 'SHA-256']
                            .map((a) => DropdownMenuItem(value: a, child: Text(a)))
                            .toList(),
                        onChanged: (v) {
                          if (v != null) setState(() => _checksumAlg = v);
                        },
                      ),
                      const Spacer(),
                      FilledButton.tonal(
                        onPressed: _hashing ? null : _computeChecksum,
                        child: Text(_hashing ? 'Hashing…' : l10n.detailChecksum),
                      ),
                    ],
                  ),
                  if (_checksumResult != null) ...[
                    const SizedBox(height: 10),
                    SelectableText(_checksumResult!, style: tokens.mono),
                  ],
                ],
              ),
            ),
          ],
        ],
      ),
    );
  }

  Widget _kv(BuildContext context, String label, String value) {
    final tokens = context.tokens;
    return Padding(
      padding: const EdgeInsets.symmetric(vertical: 5),
      child: Row(
        children: [
          Text(label, style: tokens.bodySm),
          const Spacer(),
          Text(value, style: tokens.mono),
        ],
      ),
    );
  }
}
