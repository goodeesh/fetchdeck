import 'dart:async';
import 'package:flutter/foundation.dart';
import 'package:fetchdeck/models/download_task.dart';
import 'package:fetchdeck/services/download_bridge.dart';

class DownloadsState extends ChangeNotifier {
  StreamSubscription<dynamic>? _sub;
  List<DownloadTask> _items = const [];
  int aggregateSpeedBps = 0;
  int activeCount = 0;
  String? _pendingIncomingUri;

  final StreamController<String> _incomingController = StreamController<String>.broadcast();
  Stream<String> get incomingUriStream => _incomingController.stream;

  List<DownloadTask> get allItems => _items;
  List<DownloadTask> get activeItems =>
      _items.where((t) => !t.isCompleted).toList(growable: false);
  List<DownloadTask> get completedItems =>
      _items.where((t) => t.isCompleted).toList(growable: false);
  List<DownloadTask> get torrentItems =>
      _items.where((t) => t.kind == 'TORRENT').toList(growable: false);

  String? consumePendingIncomingUri() {
    final uri = _pendingIncomingUri;
    _pendingIncomingUri = null;
    return uri;
  }

  DownloadTask? byId(String id) {
    for (final item in _items) {
      if (item.id == id) return item;
    }
    return null;
  }

  Future<void> init() async {
    try {
      _items = await DownloadBridge.getAllDownloads();
      final pending = await DownloadBridge.getPendingIntentUri();
      if (pending != null && pending.isNotEmpty) {
        _pendingIncomingUri = pending;
      }
    } catch (_) {}

    _sub = DownloadBridge.eventStream.listen(
      (event) {
        if (event is! Map) return;
        final type = event['type']?.toString();
        if (type == 'snapshot') {
          aggregateSpeedBps = (event['aggregateSpeedBps'] as num?)?.toInt() ?? 0;
          activeCount = (event['activeCount'] as num?)?.toInt() ?? 0;
          final rawItems = event['items'];
          if (rawItems is List) {
            _items = rawItems.whereType<Map>().map(DownloadTask.fromMap).toList();
          }
          notifyListeners();
        } else if (type == 'incomingUri') {
          final uri = event['uri']?.toString();
          if (uri != null && uri.isNotEmpty) {
            _incomingController.add(uri);
          }
        }
      },
      onError: (_) {},
    );
    notifyListeners();
  }

  Future<void> pause(String id) => DownloadBridge.pause(id);
  Future<void> resume(String id) => DownloadBridge.resume(id);
  Future<void> retry(String id) => DownloadBridge.retry(id);
  Future<void> cancel(String id, {bool deleteFile = false}) =>
      DownloadBridge.cancel(id, deleteFile: deleteFile);
  Future<void> pauseAll() => DownloadBridge.pauseAll();
  Future<void> resumeAll() => DownloadBridge.resumeAll();
  Future<void> updateSourceUrl(String id, String url) =>
      DownloadBridge.updateSourceUrl(id, url);

  @override
  void dispose() {
    _sub?.cancel();
    _incomingController.close();
    super.dispose();
  }
}
