import 'package:flutter/services.dart';
import 'package:fetchdeck/models/download_task.dart';

class DownloadBridge {
  DownloadBridge._();

  static const _method = MethodChannel('com.goodeesh.fetchdeck/core');
  static const _events = EventChannel('com.goodeesh.fetchdeck/events');

  static Stream<dynamic> get eventStream => _events.receiveBroadcastStream();

  static Future<ProbeResult> probeUrl({
    required String url,
    Map<String, String> headers = const {},
  }) async {
    final raw = await _method.invokeMethod<Map<dynamic, dynamic>>('probeUrl', {
      'url': url,
      'headers': headers,
    });
    return ProbeResult.fromMap(raw ?? {});
  }

  static Future<TorrentInspection> inspectTorrent(String sourcePathOrMagnet) async {
    final raw = await _method.invokeMethod<Map<dynamic, dynamic>>('inspectTorrent', {
      'sourcePathOrMagnet': sourcePathOrMagnet,
    });
    return TorrentInspection.fromMap(raw ?? {});
  }

  static Future<bool> isYtDlpUrl(String url) async {
    final ok = await _method.invokeMethod<bool>('isYtDlpUrl', {'url': url});
    return ok ?? false;
  }

  static Future<YtDlpInspection> inspectYtDlp({
    required String url,
    Map<String, String> headers = const {},
  }) async {
    final raw = await _method.invokeMethod<Map<dynamic, dynamic>>('inspectYtDlp', {
      'url': url,
      'headers': headers,
    });
    return YtDlpInspection.fromMap(raw ?? {});
  }

  static Future<String?> getYtDlpVersion() =>
      _method.invokeMethod<String>('getYtDlpVersion');

  static Future<Map<String, dynamic>> updateYtDlp({String channel = 'STABLE'}) async {
    final raw = await _method.invokeMethod<Map<dynamic, dynamic>>('updateYtDlp', {
      'channel': channel,
    });
    return Map<String, dynamic>.from(raw ?? {});
  }

  static Future<String> enqueueDownload({
    required String url,
    required String kind,
    required String fileName,
    Map<String, String> headers = const {},
    int maxConnections = 8,
    String? destinationUri,
    String? selectedVariantUrl,
    List<int>? selectedFileIndices,
    bool wifiOnly = false,
    String? checksumExpected,
    String? mimeType,
    String? formatSelector,
  }) async {
    final id = await _method.invokeMethod<String>('enqueueDownload', {
      'url': url,
      'kind': kind,
      'fileName': fileName,
      'headers': headers,
      'maxConnections': maxConnections,
      'destinationUri': destinationUri,
      'selectedVariantUrl': selectedVariantUrl,
      'selectedFileIndices': selectedFileIndices,
      'wifiOnly': wifiOnly,
      'checksumExpected': checksumExpected,
      'mimeType': mimeType,
      'formatSelector': formatSelector,
    });
    return id ?? '';
  }

  static Future<void> pause(String id) => _method.invokeMethod('pause', {'id': id});
  static Future<void> resume(String id) => _method.invokeMethod('resume', {'id': id});
  static Future<void> retry(String id) => _method.invokeMethod('retry', {'id': id});
  static Future<void> cancel(String id, {bool deleteFile = false}) =>
      _method.invokeMethod('cancel', {'id': id, 'deleteFile': deleteFile});
  static Future<void> updateSourceUrl(String id, String url) =>
      _method.invokeMethod('updateSourceUrl', {'id': id, 'url': url});
  static Future<void> pauseAll() => _method.invokeMethod('pauseAll');
  static Future<void> resumeAll() => _method.invokeMethod('resumeAll');

  static Future<String> verifyChecksum(String id, String algorithm) async {
    final result = await _method.invokeMethod<String>('verifyChecksum', {
      'id': id,
      'algorithm': algorithm,
    });
    return result ?? '';
  }

  static Future<void> updateSettings({
    required int maxConcurrent,
    required int defaultConnections,
    required int globalSpeedLimitBps,
    required bool wifiOnlyDefault,
    required bool dhtEnabled,
    required int maxUploadBps,
    required bool seedAfterComplete,
  }) {
    return _method.invokeMethod('updateSettings', {
      'maxConcurrent': maxConcurrent,
      'defaultConnections': defaultConnections,
      'globalSpeedLimitBps': globalSpeedLimitBps,
      'wifiOnlyDefault': wifiOnlyDefault,
      'dhtEnabled': dhtEnabled,
      'maxUploadBps': maxUploadBps,
      'seedAfterComplete': seedAfterComplete,
    });
  }

  static Future<List<DownloadTask>> getAllDownloads() async {
    final raw = await _method.invokeMethod<List<dynamic>>('getAllDownloads');
    if (raw == null) return const [];
    return raw.whereType<Map>().map(DownloadTask.fromMap).toList();
  }

  static Future<String?> getPendingIntentUri() =>
      _method.invokeMethod<String>('getPendingIntentUri');

  static Future<String?> pickDownloadFolder() =>
      _method.invokeMethod<String>('pickDownloadFolder');

  static Future<String?> pickTorrentFile() =>
      _method.invokeMethod<String>('pickTorrentFile');

  static Future<bool> openCompletedFile(String id) async {
    final ok = await _method.invokeMethod<bool>('openCompletedFile', {'id': id});
    return ok ?? false;
  }

  static Future<bool> hasNotificationPermission() async {
    final ok = await _method.invokeMethod<bool>('hasNotificationPermission');
    return ok ?? true;
  }

  static Future<bool> requestNotificationPermission() async {
    final ok = await _method.invokeMethod<bool>('requestNotificationPermission');
    return ok ?? false;
  }
}
