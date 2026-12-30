import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:provider/provider.dart';
import 'package:fetchdeck/l10n/l10n.dart';
import 'package:fetchdeck/models/download_task.dart';
import 'package:fetchdeck/services/download_bridge.dart';
import 'package:fetchdeck/state/app_state.dart';
import 'package:fetchdeck/theme/fetchdeck_theme.dart';
import 'package:fetchdeck/theme/mono_motion.dart';
import 'package:fetchdeck/theme/mono_tokens.dart';

class AddDownloadSheet extends StatefulWidget {
  const AddDownloadSheet({super.key, this.initialUri});

  final String? initialUri;

  static Future<void> show(BuildContext context, {String? initialUri}) {
    return showModalBottomSheet<void>(
      context: context,
      isScrollControlled: true,
      showDragHandle: true,
      builder: (_) => AddDownloadSheet(initialUri: initialUri),
    );
  }

  @override
  State<AddDownloadSheet> createState() => _AddDownloadSheetState();
}

class _AddDownloadSheetState extends State<AddDownloadSheet> {
  final _urlCtrl = TextEditingController();
  final _nameCtrl = TextEditingController();
  final _headersCtrl = TextEditingController();

  bool _probing = false;
  bool _submitting = false;
  bool _nameEditedByUser = false;
  String? _error;

  ProbeResult? _probe;
  TorrentInspection? _torrent;
  YtDlpInspection? _ytdlp;
  YtDlpPreset? _selectedPreset;
  HlsVariant? _selectedVariant;
  Set<int> _selectedFiles = {};

  late int _connections;
  late bool _wifiOnly;
  String? _destinationUri;
  String _kind = 'HTTP';
  String? _mimeType;

  @override
  void initState() {
    super.initState();
    final app = context.read<AppState>();
    _connections = app.defaultConnections;
    _wifiOnly = app.wifiOnlyDefault;
    _destinationUri = app.defaultDestinationUri;

    if (widget.initialUri != null && widget.initialUri!.isNotEmpty) {
      _urlCtrl.text = widget.initialUri!;
      _applySuggestedName(widget.initialUri!, force: true);
      WidgetsBinding.instance.addPostFrameCallback((_) => _runProbe());
    }
  }

  void _applySuggestedName(String raw, {bool force = false}) {
    if (!force && _nameEditedByUser) return;
    final suggested = suggestFileName(raw);
    if (suggested != null && suggested.isNotEmpty) {
      _nameCtrl.text = suggested;
      if (force) _nameEditedByUser = false;
    }
  }

  @override
  void dispose() {
    _urlCtrl.dispose();
    _nameCtrl.dispose();
    _headersCtrl.dispose();
    super.dispose();
  }

  Map<String, String> _parseHeaders() {
    final map = <String, String>{};
    for (final line in _headersCtrl.text.split('\n')) {
      final idx = line.indexOf(':');
      if (idx <= 0) continue;
      final k = line.substring(0, idx).trim();
      final v = line.substring(idx + 1).trim();
      if (k.isNotEmpty && v.isNotEmpty) map[k] = v;
    }
    return map;
  }

  Future<void> _paste() async {
    final data = await Clipboard.getData(Clipboard.kTextPlain);
    final text = data?.text?.trim();
    if (text != null && text.isNotEmpty) {
      setState(() {
        _urlCtrl.text = text;
        _applySuggestedName(text, force: true);
      });
      await _runProbe();
    }
  }

  Future<void> _pickTorrentFile() async {
    try {
      final path = await DownloadBridge.pickTorrentFile();
      if (path == null || path.isEmpty) return;
      setState(() {
        _urlCtrl.text = path;
        _kind = 'TORRENT';
        _applySuggestedName(path, force: true);
      });
      await _runProbe();
    } catch (e) {
      if (mounted) setState(() => _error = e.toString());
    }
  }

  Future<void> _pickFolder() async {
    try {
      final uri = await DownloadBridge.pickDownloadFolder();
      if (uri != null && mounted) {
        setState(() => _destinationUri = uri);
      }
    } catch (_) {}
  }

  Future<void> _runProbe({bool forceYtDlp = false}) async {
    final raw = _urlCtrl.text.trim();
    if (raw.isEmpty) return;

    setState(() {
      _probing = true;
      _error = null;
      _probe = null;
      _torrent = null;
      _ytdlp = null;
      _selectedPreset = null;
      _selectedVariant = null;
      _selectedFiles = {};
    });

    try {
      if (!forceYtDlp && (raw.startsWith('magnet:') || raw.toLowerCase().endsWith('.torrent'))) {
        final info = await DownloadBridge.inspectTorrent(raw);
        if (!mounted) return;
        setState(() {
          _kind = 'TORRENT';
          _torrent = info;
          if (!_nameEditedByUser || _nameCtrl.text.trim().isEmpty) {
            _nameCtrl.text = info.name;
          }
          _selectedFiles = info.files.map((f) => f.index).toSet();
        });
      } else if (forceYtDlp || await DownloadBridge.isYtDlpUrl(raw)) {
        final info = await DownloadBridge.inspectYtDlp(url: raw, headers: _parseHeaders());
        if (!mounted) return;
        setState(() {
          _kind = 'YTDLP';
          _ytdlp = info;
          _selectedPreset = info.presets.isNotEmpty ? info.presets.first : null;
          if (!_nameEditedByUser || _nameCtrl.text.trim().isEmpty) {
            _nameCtrl.text = info.title;
          }
        });
      } else {
        final res = await DownloadBridge.probeUrl(url: raw, headers: _parseHeaders());
        if (!mounted) return;
        setState(() {
          _probe = res;
          _kind = res.kind;
          _mimeType = res.mimeType;
          if (!_nameEditedByUser || _nameCtrl.text.trim().isEmpty) {
            _nameCtrl.text = res.fileName;
          }
          if (res.variants.isNotEmpty) _selectedVariant = res.variants.first;
        });
      }
    } catch (e) {
      if (mounted) setState(() => _error = e.toString());
    } finally {
      if (mounted) setState(() => _probing = false);
    }
  }

  Future<void> _submit() async {
    final raw = _urlCtrl.text.trim();
    if (raw.isEmpty) return;

    setState(() {
      _submitting = true;
      _error = null;
    });

    try {
      final app = context.read<AppState>();
      if (!app.notificationsGranted) {
        await app.requestNotificationPermission();
      }

      final inferredKind = _kind == 'YTDLP'
          ? 'YTDLP'
          : (raw.startsWith('magnet:') || raw.toLowerCase().endsWith('.torrent')
              ? 'TORRENT'
              : (raw.toLowerCase().contains('.m3u8') ? 'HLS' : _kind));
      final name = _nameCtrl.text.trim().isNotEmpty
          ? _nameCtrl.text.trim()
          : (suggestFileName(raw) ?? (inferredKind == 'TORRENT' ? 'torrent' : 'download'));

      await DownloadBridge.enqueueDownload(
        url: _kind == 'YTDLP'
            ? (_ytdlp?.webpageUrl.isNotEmpty == true ? _ytdlp!.webpageUrl : raw)
            : (_probe?.finalUrl.isNotEmpty == true ? _probe!.finalUrl : raw),
        kind: inferredKind,
        fileName: name,
        headers: _parseHeaders(),
        maxConnections: _connections,
        destinationUri: _destinationUri,
        selectedVariantUrl: _selectedVariant?.url,
        selectedFileIndices: _torrent != null ? _selectedFiles.toList() : null,
        wifiOnly: _wifiOnly,
        mimeType: _selectedPreset?.isAudio == true ? 'audio/${_selectedPreset!.audioFormat}' : _mimeType,
        formatSelector: _kind == 'YTDLP' ? _selectedPreset?.selector : null,
      );

      if (mounted) Navigator.of(context).pop();
    } catch (e) {
      if (mounted) setState(() => _error = e.toString());
    } finally {
      if (mounted) setState(() => _submitting = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final tokens = context.tokens;
    final l10n = context.l10n;
    final bottomInset = MediaQuery.of(context).viewInsets.bottom;

    return SafeArea(
      child: SingleChildScrollView(
        padding: EdgeInsets.fromLTRB(20, 4, 20, 20 + bottomInset),
        child: Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Text(l10n.addDownload, style: tokens.headingMd),
            const SizedBox(height: 14),
            Text(l10n.urlOrMagnetLabel, style: tokens.label),
            const SizedBox(height: 6),
            TextField(
              controller: _urlCtrl,
              maxLines: 2,
              minLines: 1,
              decoration: InputDecoration(
                hintText: l10n.urlOrMagnetHint,
              ),
              textInputAction: TextInputAction.done,
              onChanged: (v) => _applySuggestedName(v),
              onSubmitted: (_) => _runProbe(),
            ),
            const SizedBox(height: 10),
            Wrap(
              spacing: 8,
              runSpacing: 8,
              children: [
                ActionChip(
                  avatar: const Icon(Icons.content_paste_rounded, size: 16),
                  label: Text(l10n.paste),
                  onPressed: _paste,
                ),
                ActionChip(
                  avatar: const Icon(Icons.folder_open_rounded, size: 16),
                  label: Text(l10n.pickTorrentFile),
                  onPressed: _pickTorrentFile,
                ),
                ActionChip(
                  avatar: _probing
                      ? const SizedBox(
                          width: 14,
                          height: 14,
                          child: CircularProgressIndicator(strokeWidth: 2),
                        )
                      : const Icon(Icons.radar_rounded, size: 16),
                  label: Text(_probing ? l10n.probing : l10n.probe),
                  onPressed: _probing ? null : _runProbe,
                ),
                ActionChip(
                  avatar: const Icon(Icons.ondemand_video_rounded, size: 16),
                  label: Text(l10n.extractVideo),
                  onPressed: _probing ? null : () => _runProbe(forceYtDlp: true),
                ),
              ],
            ),
            if (_error != null) ...[
              const SizedBox(height: 12),
              Container(
                padding: const EdgeInsets.all(12),
                decoration: BoxDecoration(
                  color: tokens.danger.withValues(alpha: 0.12),
                  borderRadius: BorderRadius.circular(FetchDeckTheme.radiusMd),
                  border: Border.all(color: tokens.danger.withValues(alpha: 0.4)),
                ),
                child: Text(_error!, style: tokens.bodySm.copyWith(color: tokens.danger)),
              ),
            ],
            if (_ytdlp != null) ...[
              const SizedBox(height: 12),
              Container(
                padding: const EdgeInsets.all(12),
                decoration: BoxDecoration(
                  color: tokens.surface,
                  borderRadius: BorderRadius.circular(FetchDeckTheme.radiusMd),
                  border: Border.all(color: tokens.surfaceBorder),
                ),
                child: Row(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    if (_ytdlp!.thumbnailUrl != null)
                      ClipRRect(
                        borderRadius: BorderRadius.circular(8),
                        child: Image.network(
                          _ytdlp!.thumbnailUrl!,
                          width: 72,
                          height: 48,
                          fit: BoxFit.cover,
                          errorBuilder: (_, _, _) => Icon(
                            Icons.ondemand_video_rounded,
                            color: tokens.primary,
                            size: 28,
                          ),
                        ),
                      )
                    else
                      Icon(Icons.ondemand_video_rounded, color: tokens.primary, size: 28),
                    const SizedBox(width: 10),
                    Expanded(
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        children: [
                          Text(
                            _ytdlp!.title,
                            maxLines: 2,
                            overflow: TextOverflow.ellipsis,
                            style: tokens.bodySm.copyWith(
                              color: tokens.textPrimary,
                              fontWeight: FontWeight.w600,
                            ),
                          ),
                          const SizedBox(height: 2),
                          Text(
                            [
                              if (_ytdlp!.uploader != null) _ytdlp!.uploader!,
                              if (_ytdlp!.durationSec > 0) formatDuration(_ytdlp!.durationSec),
                            ].join(' · '),
                            style: tokens.bodySm,
                          ),
                        ],
                      ),
                    ),
                  ],
                ),
              ),
              if (_ytdlp!.presets.isNotEmpty) ...[
                const SizedBox(height: 12),
                Text(l10n.qualityLabel, style: tokens.label),
                const SizedBox(height: 6),
                Wrap(
                  spacing: 8,
                  runSpacing: 6,
                  children: _ytdlp!.presets.map((p) {
                    final selected = _selectedPreset?.id == p.id;
                    return ChoiceChip(
                      avatar: Icon(
                        p.isAudio ? Icons.audiotrack_rounded : Icons.videocam_outlined,
                        size: 15,
                      ),
                      label: Text(p.label),
                      selected: selected,
                      onSelected: (_) => setState(() => _selectedPreset = p),
                    );
                  }).toList(),
                ),
              ],
            ],
            if (_probe != null) ...[
              const SizedBox(height: 12),
              Container(
                padding: const EdgeInsets.all(12),
                decoration: BoxDecoration(
                  color: tokens.surface,
                  borderRadius: BorderRadius.circular(FetchDeckTheme.radiusMd),
                  border: Border.all(color: tokens.surfaceBorder),
                ),
                child: Row(
                  children: [
                    Icon(
                      _probe!.kind == 'HLS' ? Icons.live_tv_rounded : Icons.insert_drive_file_rounded,
                      color: tokens.primary,
                      size: 20,
                    ),
                    const SizedBox(width: 10),
                    Expanded(
                      child: Text(
                        _probe!.kind == 'HLS'
                            ? 'HLS stream${_probe!.variants.isNotEmpty ? ' · ${_probe!.variants.length} qualities' : ''}'
                            : '${formatBytes(_probe!.totalBytes)} · ${_probe!.acceptRanges ? 'Resumable · Multi-segment' : 'Single stream'}',
                        style: tokens.bodySm.copyWith(color: tokens.textPrimary),
                      ),
                    ),
                  ],
                ),
              ),
            ],
            if (_probe != null && _probe!.variants.isNotEmpty) ...[
              const SizedBox(height: 12),
              Text(l10n.qualityLabel, style: tokens.label),
              const SizedBox(height: 6),
              Wrap(
                spacing: 8,
                runSpacing: 6,
                children: _probe!.variants.map((v) {
                  final selected = _selectedVariant?.url == v.url;
                  return ChoiceChip(
                    label: Text(v.label),
                    selected: selected,
                    onSelected: (_) => setState(() => _selectedVariant = v),
                  );
                }).toList(),
              ),
            ],
            if (_torrent != null && _torrent!.files.isNotEmpty) ...[
              const SizedBox(height: 12),
              Text(
                '${l10n.selectFilesLabel} (${_selectedFiles.length}/${_torrent!.files.length})',
                style: tokens.label,
              ),
              const SizedBox(height: 6),
              Container(
                constraints: const BoxConstraints(maxHeight: 160),
                decoration: BoxDecoration(
                  color: tokens.surface,
                  borderRadius: BorderRadius.circular(FetchDeckTheme.radiusMd),
                  border: Border.all(color: tokens.surfaceBorder),
                ),
                child: ListView.builder(
                  shrinkWrap: true,
                  itemCount: _torrent!.files.length,
                  itemBuilder: (context, i) {
                    final f = _torrent!.files[i];
                    final checked = _selectedFiles.contains(f.index);
                    return CheckboxListTile(
                      dense: true,
                      value: checked,
                      title: Text(f.path, maxLines: 1, overflow: TextOverflow.ellipsis),
                      subtitle: Text(formatBytes(f.sizeBytes), style: tokens.bodySm),
                      onChanged: (v) {
                        setState(() {
                          if (v == true) {
                            _selectedFiles.add(f.index);
                          } else {
                            _selectedFiles.remove(f.index);
                          }
                        });
                      },
                    );
                  },
                ),
              ),
            ],
            const SizedBox(height: 14),
            Text(l10n.fileNameLabel, style: tokens.label),
            const SizedBox(height: 6),
            TextField(
              controller: _nameCtrl,
              decoration: InputDecoration(hintText: l10n.fileNameLabel),
              onChanged: (_) => _nameEditedByUser = true,
            ),
            if (_kind != 'TORRENT' && _kind != 'YTDLP') ...[
              const SizedBox(height: 14),
              Row(
                children: [
                  Text('${l10n.connectionsLabel}: $_connections', style: tokens.bodyMd),
                  const Spacer(),
                ],
              ),
              Slider(
                min: 1,
                max: 16,
                divisions: 15,
                value: _connections.toDouble(),
                onChanged: (v) => setState(() => _connections = v.round()),
              ),
            ],
            SwitchListTile(
              contentPadding: EdgeInsets.zero,
              title: Text(l10n.wifiOnlyLabel),
              value: _wifiOnly,
              onChanged: (v) => setState(() => _wifiOnly = v),
            ),
            ListTile(
              contentPadding: EdgeInsets.zero,
              dense: true,
              leading: const Icon(Icons.folder_outlined),
              title: Text(l10n.destinationLabel),
              subtitle: Text(
                _destinationUri == null ? l10n.defaultDownloadsFolder : 'Custom folder',
                style: tokens.bodySm,
              ),
              trailing: TextButton(
                onPressed: _pickFolder,
                child: Text(l10n.changeFolder),
              ),
            ),
            ExpansionTile(
              tilePadding: EdgeInsets.zero,
              title: Text(l10n.customHeadersLabel, style: tokens.bodyMd),
              children: [
                TextField(
                  controller: _headersCtrl,
                  maxLines: 3,
                  minLines: 2,
                  decoration: InputDecoration(hintText: l10n.customHeadersHint),
                  style: tokens.mono,
                ),
                const SizedBox(height: 8),
              ],
            ),
            const SizedBox(height: 14),
            SizedBox(
              width: double.infinity,
              child: SpringPress(
                child: FilledButton.icon(
                  icon: _submitting
                      ? const SizedBox(
                          width: 16,
                          height: 16,
                          child: CircularProgressIndicator(strokeWidth: 2),
                        )
                      : const Icon(Icons.download_rounded),
                  label: Text(l10n.startDownload),
                  onPressed: _submitting ? null : _submit,
                ),
              ),
            ),
          ],
        ),
      ),
    );
  }
}
