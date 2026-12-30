class DownloadSegment {
  const DownloadSegment({
    required this.index,
    required this.start,
    required this.end,
    required this.current,
    required this.state,
  });

  final int index;
  final int start;
  final int end;
  final int current;
  final String state;

  factory DownloadSegment.fromMap(Map<dynamic, dynamic> m) => DownloadSegment(
        index: (m['index'] as num?)?.toInt() ?? 0,
        start: (m['start'] as num?)?.toInt() ?? 0,
        end: (m['end'] as num?)?.toInt() ?? 0,
        current: (m['current'] as num?)?.toInt() ?? 0,
        state: m['state']?.toString() ?? 'PENDING',
      );
}

class DownloadTask {
  const DownloadTask({
    required this.id,
    required this.url,
    required this.kind,
    required this.status,
    required this.fileName,
    required this.totalBytes,
    required this.downloadedBytes,
    required this.speedBps,
    required this.uploadSpeedBps,
    required this.etaSeconds,
    required this.connectionsActive,
    required this.maxConnections,
    required this.acceptRanges,
    required this.wifiOnly,
    required this.createdAt,
    required this.updatedAt,
    required this.segments,
    this.finalUrl,
    this.mimeType,
    this.destinationUri,
    this.outputUri,
    this.infoHash,
    this.peers,
    this.seeds,
    this.errorMessage,
    this.checksumExpected,
  });

  final String id;
  final String url;
  final String? finalUrl;
  final String kind; // HTTP, HLS, TORRENT
  final String status; // QUEUED, PROBING, RUNNING, PAUSED, WAITING_NETWORK, MERGING, COMPLETED, FAILED, CANCELLED
  final String fileName;
  final String? mimeType;
  final int totalBytes;
  final int downloadedBytes;
  final int speedBps;
  final int uploadSpeedBps;
  final int etaSeconds;
  final int connectionsActive;
  final int maxConnections;
  final bool acceptRanges;
  final bool wifiOnly;
  final String? destinationUri;
  final String? outputUri;
  final String? infoHash;
  final int? peers;
  final int? seeds;
  final String? errorMessage;
  final String? checksumExpected;
  final int createdAt;
  final int updatedAt;
  final List<DownloadSegment> segments;

  bool get isCompleted => status == 'COMPLETED';
  bool get isActive =>
      status == 'RUNNING' ||
      status == 'QUEUED' ||
      status == 'PROBING' ||
      status == 'MERGING' ||
      status == 'WAITING_NETWORK';
  bool get isRunning => status == 'RUNNING';

  double? get progressFraction {
    if (status == 'COMPLETED') return 1.0;
    if (totalBytes <= 0) return null;
    return (downloadedBytes / totalBytes).clamp(0.0, 1.0);
  }

  factory DownloadTask.fromMap(Map<dynamic, dynamic> m) {
    final rawSegs = m['segments'];
    final segs = rawSegs is List
        ? rawSegs.whereType<Map>().map(DownloadSegment.fromMap).toList()
        : const <DownloadSegment>[];
    return DownloadTask(
      id: m['id']?.toString() ?? '',
      url: m['url']?.toString() ?? '',
      finalUrl: m['finalUrl']?.toString(),
      kind: m['kind']?.toString() ?? 'HTTP',
      status: m['status']?.toString() ?? 'PAUSED',
      fileName: m['fileName']?.toString() ?? 'download',
      mimeType: m['mimeType']?.toString(),
      totalBytes: (m['totalBytes'] as num?)?.toInt() ?? -1,
      downloadedBytes: (m['downloadedBytes'] as num?)?.toInt() ?? 0,
      speedBps: (m['speedBps'] as num?)?.toInt() ?? 0,
      uploadSpeedBps: (m['uploadSpeedBps'] as num?)?.toInt() ?? 0,
      etaSeconds: (m['etaSeconds'] as num?)?.toInt() ?? -1,
      connectionsActive: (m['connectionsActive'] as num?)?.toInt() ?? 0,
      maxConnections: (m['maxConnections'] as num?)?.toInt() ?? 8,
      acceptRanges: m['acceptRanges'] as bool? ?? false,
      wifiOnly: m['wifiOnly'] as bool? ?? false,
      destinationUri: m['destinationUri']?.toString(),
      outputUri: m['outputUri']?.toString(),
      infoHash: m['infoHash']?.toString(),
      peers: (m['peers'] as num?)?.toInt(),
      seeds: (m['seeds'] as num?)?.toInt(),
      errorMessage: m['errorMessage']?.toString(),
      checksumExpected: m['checksumExpected']?.toString(),
      createdAt: (m['createdAt'] as num?)?.toInt() ?? 0,
      updatedAt: (m['updatedAt'] as num?)?.toInt() ?? 0,
      segments: segs,
    );
  }
}

class HlsVariant {
  const HlsVariant({
    required this.label,
    required this.bandwidth,
    required this.url,
    this.resolution,
  });

  final String label;
  final int bandwidth;
  final String? resolution;
  final String url;

  factory HlsVariant.fromMap(Map<dynamic, dynamic> m) => HlsVariant(
        label: m['label']?.toString() ?? 'Stream',
        bandwidth: (m['bandwidth'] as num?)?.toInt() ?? 0,
        resolution: m['resolution']?.toString(),
        url: m['url']?.toString() ?? '',
      );
}

class ProbeResult {
  const ProbeResult({
    required this.kind,
    required this.finalUrl,
    required this.fileName,
    required this.totalBytes,
    required this.acceptRanges,
    this.mimeType,
    this.variants = const [],
  });

  final String kind;
  final String finalUrl;
  final String fileName;
  final int totalBytes;
  final bool acceptRanges;
  final String? mimeType;
  final List<HlsVariant> variants;

  factory ProbeResult.fromMap(Map<dynamic, dynamic> m) {
    final rawVariants = m['variants'];
    final variants = rawVariants is List
        ? rawVariants.whereType<Map>().map(HlsVariant.fromMap).toList()
        : const <HlsVariant>[];
    return ProbeResult(
      kind: m['kind']?.toString() ?? 'HTTP',
      finalUrl: m['finalUrl']?.toString() ?? '',
      fileName: m['fileName']?.toString() ?? 'download',
      totalBytes: (m['totalBytes'] as num?)?.toInt() ?? -1,
      acceptRanges: m['acceptRanges'] as bool? ?? false,
      mimeType: m['mimeType']?.toString(),
      variants: variants,
    );
  }
}

class TorrentFileItem {
  const TorrentFileItem({
    required this.index,
    required this.path,
    required this.sizeBytes,
  });

  final int index;
  final String path;
  final int sizeBytes;

  factory TorrentFileItem.fromMap(Map<dynamic, dynamic> m) => TorrentFileItem(
        index: (m['index'] as num?)?.toInt() ?? 0,
        path: m['path']?.toString() ?? '',
        sizeBytes: (m['sizeBytes'] as num?)?.toInt() ?? 0,
      );
}

class TorrentInspection {
  const TorrentInspection({
    required this.name,
    required this.infoHash,
    required this.totalBytes,
    required this.files,
  });

  final String name;
  final String infoHash;
  final int totalBytes;
  final List<TorrentFileItem> files;

  factory TorrentInspection.fromMap(Map<dynamic, dynamic> m) {
    final rawFiles = m['files'];
    final files = rawFiles is List
        ? rawFiles.whereType<Map>().map(TorrentFileItem.fromMap).toList()
        : const <TorrentFileItem>[];
    return TorrentInspection(
      name: m['name']?.toString() ?? 'Torrent',
      infoHash: m['infoHash']?.toString() ?? '',
      totalBytes: (m['totalBytes'] as num?)?.toInt() ?? 0,
      files: files,
    );
  }
}

class YtDlpPreset {
  const YtDlpPreset({
    required this.id,
    required this.label,
    required this.selector,
    this.isAudio = false,
    this.audioFormat,
    this.height,
  });

  final String id;
  final String label;
  final String selector;
  final bool isAudio;
  final String? audioFormat;
  final int? height;

  factory YtDlpPreset.fromMap(Map<dynamic, dynamic> m) => YtDlpPreset(
        id: m['id']?.toString() ?? 'best',
        label: m['label']?.toString() ?? 'Best (Auto MP4)',
        selector: m['selector']?.toString() ?? '',
        isAudio: m['isAudio'] as bool? ?? false,
        audioFormat: m['audioFormat']?.toString(),
        height: (m['height'] as num?)?.toInt(),
      );
}

class YtDlpInspection {
  const YtDlpInspection({
    required this.title,
    required this.durationSec,
    required this.webpageUrl,
    required this.presets,
    this.uploader,
    this.thumbnailUrl,
  });

  final String title;
  final String? uploader;
  final int durationSec;
  final String? thumbnailUrl;
  final String webpageUrl;
  final List<YtDlpPreset> presets;

  factory YtDlpInspection.fromMap(Map<dynamic, dynamic> m) {
    final rawPresets = m['presets'];
    final presets = rawPresets is List
        ? rawPresets.whereType<Map>().map(YtDlpPreset.fromMap).toList()
        : const <YtDlpPreset>[];
    return YtDlpInspection(
      title: m['title']?.toString() ?? 'video',
      uploader: m['uploader']?.toString(),
      durationSec: (m['durationSec'] as num?)?.toInt() ?? 0,
      thumbnailUrl: m['thumbnailUrl']?.toString(),
      webpageUrl: m['webpageUrl']?.toString() ?? '',
      presets: presets,
    );
  }
}

String formatDuration(int seconds) {
  if (seconds <= 0) return '—';
  final h = seconds ~/ 3600;
  final m = (seconds % 3600) ~/ 60;
  final s = seconds % 60;
  final ss = s.toString().padLeft(2, '0');
  if (h > 0) return '$h:${m.toString().padLeft(2, '0')}:$ss';
  return '$m:$ss';
}

String formatBytes(int bytes) {
  if (bytes < 0) return '—';
  if (bytes >= 1024 * 1024 * 1024) {
    return '${(bytes / (1024 * 1024 * 1024)).toStringAsFixed(2)} GB';
  }
  if (bytes >= 1024 * 1024) {
    return '${(bytes / (1024 * 1024)).toStringAsFixed(1)} MB';
  }
  if (bytes >= 1024) {
    return '${(bytes / 1024).toStringAsFixed(0)} KB';
  }
  return '$bytes B';
}

String formatSpeed(int bps) {
  if (bps <= 0) return '0 B/s';
  if (bps >= 1024 * 1024) return '${(bps / (1024 * 1024)).toStringAsFixed(1)} MB/s';
  if (bps >= 1024) return '${(bps / 1024).toStringAsFixed(0)} KB/s';
  return '$bps B/s';
}

String formatEta(int seconds) {
  if (seconds < 0) return '—';
  if (seconds < 60) return '${seconds}s';
  final m = seconds ~/ 60;
  final s = seconds % 60;
  if (m < 60) return '${m}m ${s}s';
  final h = m ~/ 60;
  return '${h}h ${m % 60}m';
}

/// Best-effort filename extraction from a URL, magnet link, or local file path
/// so the Add Download sheet shows a real name immediately (even before probing).
String? suggestFileName(String raw) {
  final trimmed = raw.trim();
  if (trimmed.isEmpty) return null;

  String sanitize(String name) =>
      name.replaceAll(RegExp(r'[/\\:*?"<>|\x00-\x1F]'), '_').trim().replaceAll(RegExp(r'^\.+|\.+$'), '');

  // Magnet link: ?dn=...
  if (trimmed.toLowerCase().startsWith('magnet:')) {
    final match = RegExp(r'[?&]dn=([^&]+)', caseSensitive: false).firstMatch(trimmed);
    if (match != null) {
      final decoded = Uri.decodeQueryComponent(match.group(1)!);
      final clean = sanitize(decoded);
      if (clean.isNotEmpty) return clean;
    }
    return null;
  }

  // Local path (e.g. picked/incoming .torrent file)
  if (trimmed.startsWith('/')) {
    final base = trimmed.split('/').last;
    final clean = sanitize(base);
    if (clean.isNotEmpty) return clean;
    return null;
  }

  final uri = Uri.tryParse(trimmed);
  if (uri == null) return null;

  // Query parameters commonly carrying filenames (e.g. S3 signed URLs, CDNs)
  final rcd = uri.queryParameters['response-content-disposition'];
  if (rcd != null && rcd.isNotEmpty) {
    final extMatch = RegExp(r"filename\*\s*=\s*[^']*''([^;\s]+)", caseSensitive: false).firstMatch(rcd);
    if (extMatch != null) {
      final clean = sanitize(Uri.decodeFull(extMatch.group(1)!));
      if (clean.isNotEmpty) return clean;
    }
    final stdMatch = RegExp(r'filename\s*=\s*"?([^";]+)"?', caseSensitive: false).firstMatch(rcd);
    if (stdMatch != null) {
      final clean = sanitize(stdMatch.group(1)!);
      if (clean.isNotEmpty) return clean;
    }
  }
  for (final key in const ['filename', 'file', 'name', 'title']) {
    final val = uri.queryParameters[key];
    if (val != null && val.trim().isNotEmpty) {
      final clean = sanitize(Uri.decodeQueryComponent(val.trim()));
      if (clean.isNotEmpty) return clean;
    }
  }

  // Last non-empty path segment
  if (uri.pathSegments.isNotEmpty) {
    final last = uri.pathSegments.lastWhere((s) => s.trim().isNotEmpty, orElse: () => '');
    if (last.isNotEmpty) {
      String decoded;
      try {
        decoded = Uri.decodeComponent(last);
      } catch (_) {
        decoded = last;
      }
      final clean = sanitize(decoded);
      if (clean.isNotEmpty) return clean;
    }
  }

  return null;
}
