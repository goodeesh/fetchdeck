import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:provider/provider.dart';
import 'package:fetchdeck/l10n/l10n.dart';
import 'package:fetchdeck/models/download_task.dart';
import 'package:fetchdeck/screens/download_detail_screen.dart';
import 'package:fetchdeck/services/download_bridge.dart';
import 'package:fetchdeck/state/downloads_state.dart';
import 'package:fetchdeck/theme/fetchdeck_theme.dart';
import 'package:fetchdeck/theme/mono_motion.dart';
import 'package:fetchdeck/theme/mono_tokens.dart';
import 'package:fetchdeck/widgets/progress_bars.dart';
import 'package:fetchdeck/widgets/ui.dart';

enum DownloadsTabMode { active, completed, torrents }

class DownloadsScreen extends StatefulWidget {
  const DownloadsScreen({super.key, required this.mode});

  final DownloadsTabMode mode;

  @override
  State<DownloadsScreen> createState() => _DownloadsScreenState();
}

class _DownloadsScreenState extends State<DownloadsScreen> {
  String _kindFilter = 'ALL';

  @override
  Widget build(BuildContext context) {
    final l10n = context.l10n;
    final tokens = context.tokens;
    final state = context.watch<DownloadsState>();

    final base = switch (widget.mode) {
      DownloadsTabMode.active => state.activeItems,
      DownloadsTabMode.completed => state.completedItems,
      DownloadsTabMode.torrents => state.torrentItems,
    };

    final items = widget.mode == DownloadsTabMode.torrents || _kindFilter == 'ALL'
        ? base
        : base.where((t) => t.kind == _kindFilter).toList(growable: false);

    return Column(
      children: [
        if (widget.mode == DownloadsTabMode.active && state.activeCount > 0)
          Padding(
            padding: const EdgeInsets.fromLTRB(16, 4, 16, 8),
            child: card(
              context,
              padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 12),
              child: Row(
                children: [
                  Icon(Icons.speed_rounded, color: tokens.primary, size: 20),
                  const SizedBox(width: 10),
                  Text(
                    '${state.activeCount} active · ${formatSpeed(state.aggregateSpeedBps)}',
                    style: tokens.bodyMd.copyWith(
                      color: tokens.textPrimary,
                      fontWeight: FontWeight.w600,
                    ),
                  ),
                ],
              ),
            ),
          ),
        if (widget.mode != DownloadsTabMode.torrents)
          SingleChildScrollView(
            scrollDirection: Axis.horizontal,
            padding: const EdgeInsets.fromLTRB(16, 4, 16, 8),
            child: Row(
              children: [
                _chip('ALL', l10n.filterAll),
                const SizedBox(width: 8),
                _chip('HTTP', l10n.filterHttp),
                const SizedBox(width: 8),
                _chip('HLS', l10n.filterHls),
                const SizedBox(width: 8),
                _chip('YTDLP', l10n.filterVideo),
                const SizedBox(width: 8),
                _chip('TORRENT', l10n.filterTorrent),
              ],
            ),
          ),
        Expanded(
          child: items.isEmpty
              ? emptyState(
                  context,
                  icon: switch (widget.mode) {
                    DownloadsTabMode.active => Icons.downloading_rounded,
                    DownloadsTabMode.completed => Icons.check_circle_outline_rounded,
                    DownloadsTabMode.torrents => Icons.hub_outlined,
                  },
                  title: switch (widget.mode) {
                    DownloadsTabMode.active => l10n.emptyActiveTitle,
                    DownloadsTabMode.completed => l10n.emptyCompletedTitle,
                    DownloadsTabMode.torrents => l10n.emptyTorrentsTitle,
                  },
                  body: switch (widget.mode) {
                    DownloadsTabMode.active => l10n.emptyActiveBody,
                    DownloadsTabMode.completed => l10n.emptyCompletedBody,
                    DownloadsTabMode.torrents => l10n.emptyTorrentsBody,
                  },
                )
              : ListView.separated(
                  padding: const EdgeInsets.fromLTRB(16, 6, 16, 96),
                  itemCount: items.length,
                  separatorBuilder: (_, _) => const SizedBox(height: 10),
                  itemBuilder: (context, i) => _DownloadCard(task: items[i]),
                ),
        ),
      ],
    );
  }

  Widget _chip(String key, String label) {
    return ChoiceChip(
      label: Text(label),
      selected: _kindFilter == key,
      onSelected: (_) => setState(() => _kindFilter = key),
    );
  }
}

class _DownloadCard extends StatelessWidget {
  const _DownloadCard({required this.task});

  final DownloadTask task;

  IconData _iconFor(String kind) => switch (kind) {
        'HLS' => Icons.live_tv_rounded,
        'YTDLP' => Icons.ondemand_video_rounded,
        'TORRENT' => Icons.hub_rounded,
        _ => Icons.insert_drive_file_rounded,
      };

  String _statusLabel(AppLocalizations l10n, String status) => switch (status) {
        'QUEUED' => l10n.statusQueued,
        'PROBING' => l10n.statusProbing,
        'RUNNING' => l10n.statusRunning,
        'PAUSED' => l10n.statusPaused,
        'WAITING_NETWORK' => l10n.statusWaitingNetwork,
        'MERGING' => l10n.statusMerging,
        'COMPLETED' => l10n.statusCompleted,
        'FAILED' => l10n.statusFailed,
        _ => l10n.statusCancelled,
      };

  Future<void> _showRowMenu(BuildContext context) async {
    HapticFeedback.mediumImpact();
    final l10n = context.l10n;
    final tokens = context.tokens;
    final state = context.read<DownloadsState>();

    await showModalBottomSheet<void>(
      context: context,
      showDragHandle: true,
      builder: (sheetCtx) => SafeArea(
        child: Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Padding(
              padding: const EdgeInsets.fromLTRB(20, 0, 20, 10),
              child: Text(
                task.fileName,
                maxLines: 2,
                overflow: TextOverflow.ellipsis,
                style: tokens.headingSm.copyWith(fontSize: 15),
              ),
            ),
            Divider(color: tokens.surfaceBorder),
            if (task.isCompleted)
              ListTile(
                leading: Icon(Icons.open_in_new_rounded, color: tokens.primary),
                title: Text(l10n.openFile),
                onTap: () {
                  Navigator.pop(sheetCtx);
                  DownloadBridge.openCompletedFile(task.id);
                },
              )
            else if (task.isRunning || task.status == 'QUEUED')
              ListTile(
                leading: const Icon(Icons.pause_rounded),
                title: Text(l10n.pause),
                onTap: () {
                  Navigator.pop(sheetCtx);
                  state.pause(task.id);
                },
              )
            else
              ListTile(
                leading: Icon(
                  task.status == 'FAILED' ? Icons.refresh_rounded : Icons.play_arrow_rounded,
                  color: tokens.primary,
                ),
                title: Text(task.status == 'FAILED' ? l10n.retry : l10n.resume),
                onTap: () {
                  Navigator.pop(sheetCtx);
                  state.resume(task.id);
                },
              ),
            ListTile(
              leading: const Icon(Icons.info_outline_rounded),
              title: Text(l10n.detailTitle),
              onTap: () {
                Navigator.pop(sheetCtx);
                Navigator.of(context).push(
                  MaterialPageRoute(builder: (_) => DownloadDetailScreen(downloadId: task.id)),
                );
              },
            ),
            ListTile(
              leading: const Icon(Icons.link_rounded),
              title: Text(l10n.copyLink),
              onTap: () async {
                Navigator.pop(sheetCtx);
                await Clipboard.setData(ClipboardData(text: task.url));
                if (context.mounted) {
                  ScaffoldMessenger.of(context).showSnackBar(
                    SnackBar(content: Text(l10n.linkCopied)),
                  );
                }
              },
            ),
            if (!task.isCompleted && task.kind != 'TORRENT')
              ListTile(
                leading: const Icon(Icons.edit_outlined),
                title: Text(l10n.detailUpdateUrl),
                onTap: () {
                  Navigator.pop(sheetCtx);
                  _editUrl(context, state);
                },
              ),
            ListTile(
              leading: const Icon(Icons.remove_circle_outline_rounded),
              title: Text(l10n.removeFromList),
              onTap: () {
                Navigator.pop(sheetCtx);
                state.cancel(task.id, deleteFile: false);
              },
            ),
            ListTile(
              leading: Icon(Icons.delete_forever_rounded, color: tokens.danger),
              title: Text(
                l10n.deleteWithFile,
                style: TextStyle(color: tokens.danger),
              ),
              onTap: () {
                Navigator.pop(sheetCtx);
                _confirmDeleteWithFile(context, state);
              },
            ),
            const SizedBox(height: 8),
          ],
        ),
      ),
    );
  }

  Future<void> _editUrl(BuildContext context, DownloadsState state) async {
    final l10n = context.l10n;
    final ctrl = TextEditingController(text: task.url);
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

  Future<void> _confirmDeleteWithFile(BuildContext context, DownloadsState state) async {
    final l10n = context.l10n;
    final confirmed = await showDialog<bool>(
      context: context,
      builder: (ctx) => AlertDialog(
        title: Text(l10n.confirmDeleteTitle),
        content: Text(l10n.confirmDeleteBody),
        actions: [
          TextButton(onPressed: () => Navigator.pop(ctx, false), child: Text(l10n.cancel)),
          FilledButton(
            style: FilledButton.styleFrom(
              backgroundColor: context.tokens.danger,
              foregroundColor: Colors.white,
            ),
            onPressed: () => Navigator.pop(ctx, true),
            child: Text(l10n.delete),
          ),
        ],
      ),
    );
    if (confirmed == true) {
      await state.cancel(task.id, deleteFile: true);
    }
  }

  @override
  Widget build(BuildContext context) {
    final tokens = context.tokens;
    final l10n = context.l10n;
    final state = context.read<DownloadsState>();
    final radius = BorderRadius.circular(FetchDeckTheme.radiusLg);

    final statusColor = switch (task.status) {
      'COMPLETED' => tokens.success,
      'FAILED' => tokens.danger,
      'WAITING_NETWORK' => tokens.warning,
      'PAUSED' => tokens.textMuted,
      _ => tokens.primary,
    };

    return SpringPress(
      child: Material(
        color: tokens.surface,
        borderRadius: radius,
        child: InkWell(
          borderRadius: radius,
          onTap: () => Navigator.of(context).push(
            MaterialPageRoute(builder: (_) => DownloadDetailScreen(downloadId: task.id)),
          ),
          onLongPress: () => _showRowMenu(context),
          child: Container(
            padding: const EdgeInsets.all(14),
            decoration: BoxDecoration(
              borderRadius: radius,
              border: Border.all(color: tokens.surfaceBorder),
            ),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Row(
                  children: [
                    Container(
                      width: 40,
                      height: 40,
                      decoration: BoxDecoration(
                        color: tokens.surfaceHigh,
                        borderRadius: BorderRadius.circular(FetchDeckTheme.radiusMd),
                      ),
                      child: Icon(_iconFor(task.kind), color: tokens.primary, size: 20),
                    ),
                    const SizedBox(width: 12),
                    Expanded(
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        children: [
                          Text(
                            task.fileName,
                            maxLines: 1,
                            overflow: TextOverflow.ellipsis,
                            style: tokens.headingSm.copyWith(fontSize: 14),
                          ),
                          const SizedBox(height: 3),
                          Row(
                            children: [
                              statusBadge(context, _statusLabel(l10n, task.status), statusColor),
                              const SizedBox(width: 8),
                              Text(task.kind, style: tokens.bodySm),
                              if (task.kind == 'TORRENT' && task.isRunning) ...[
                                const SizedBox(width: 8),
                                Text('${task.peers ?? 0}p/${task.seeds ?? 0}s', style: tokens.bodySm),
                              ],
                            ],
                          ),
                        ],
                      ),
                    ),
                    if (task.isCompleted)
                      IconButton(
                        tooltip: l10n.openFile,
                        icon: Icon(Icons.open_in_new_rounded, color: tokens.primary),
                        onPressed: () => DownloadBridge.openCompletedFile(task.id),
                      )
                    else if (task.isRunning || task.status == 'QUEUED')
                      IconButton(
                        tooltip: l10n.pause,
                        icon: const Icon(Icons.pause_rounded),
                        onPressed: () => state.pause(task.id),
                      )
                    else
                      IconButton(
                        tooltip: task.status == 'FAILED' ? l10n.retry : l10n.resume,
                        icon: Icon(
                          task.status == 'FAILED' ? Icons.refresh_rounded : Icons.play_arrow_rounded,
                        ),
                        onPressed: () => state.resume(task.id),
                      ),
                  ],
                ),
                const SizedBox(height: 10),
                SegmentedProgressBar(task: task, height: 6),
                if (task.status == 'FAILED' &&
                    task.errorMessage != null &&
                    task.errorMessage!.isNotEmpty) ...[
                  const SizedBox(height: 6),
                  Text(
                    task.errorMessage!,
                    maxLines: 2,
                    overflow: TextOverflow.ellipsis,
                    style: tokens.bodySm.copyWith(color: tokens.danger, fontSize: 11),
                  ),
                ],
                const SizedBox(height: 6),
                Row(
                  children: [
                    Text(
                      '${formatBytes(task.downloadedBytes)} / ${formatBytes(task.totalBytes)}',
                      style: tokens.bodySm,
                    ),
                    const Spacer(),
                    if (task.isRunning)
                      Text(
                        '${formatSpeed(task.speedBps)} · ${formatEta(task.etaSeconds)}',
                        style: tokens.mono.copyWith(fontSize: 11),
                      ),
                  ],
                ),
              ],
            ),
          ),
        ),
      ),
    );
  }
}
