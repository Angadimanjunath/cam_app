import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'dart:async';

void main() {
  runApp(const ProCameraApp());
}

class ProCameraApp extends StatelessWidget {
  const ProCameraApp({super.key});

  @override
  Widget build(BuildContext context) {
    return MaterialApp(
      debugShowCheckedModeBanner: false,
      title: 'Pro Camera',
      theme: ThemeData(
        useMaterial3: true,
        brightness: Brightness.dark,
        colorSchemeSeed: const Color(0xFF2196F3),
      ),
      home: const CameraScreen(),
    );
  }
}

class CameraScreen extends StatefulWidget {
  const CameraScreen({super.key});

  @override
  State<CameraScreen> createState() => _CameraScreenState();
}

class _CameraScreenState extends State<CameraScreen> with WidgetsBindingObserver {
  static const MethodChannel _channel = MethodChannel('pro_camera');

  int? _previewTextureId;
  bool _isRecording = false;
  bool _isBusy = false;
  String _status = 'Initializing...';
  String _lensFacing = 'back';
  bool _showProMode = false;

  // Camera capabilities
  List<String> _availableResolutions = [];
  String _selectedResolution = '1920x1080';
  int _minIso = 100;
  int _maxIso = 3200;
  int _minShutterSpeed = 1; // microseconds
  int _maxShutterSpeed = 33000; // microseconds
  double _minZoom = 1.0;
  double _maxZoom = 10.0;

  // Current settings
  int _currentIso = 400;
  int _currentShutterSpeed = 8000; // microseconds (1/125s)
  double _currentZoom = 1.0;
  String _flashMode = 'off'; // off, on, auto, torch
  final String _focusMode = 'auto'; // auto, manual
  String _whiteBalance = 'auto'; // auto, daylight, cloudy, tungsten, fluorescent
  bool _isManualMode = false;

  String? _lastVideoPath;
  Timer? _recordingTimer;
  int _recordingSeconds = 0;

  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addObserver(this);
    // Initialize camera after first frame
    WidgetsBinding.instance.addPostFrameCallback((_) {
      _initializeCamera();
    });
  }

  @override
  void dispose() {
    _recordingTimer?.cancel();
    WidgetsBinding.instance.removeObserver(this);
    super.dispose();
  }

  @override
  void didChangeAppLifecycleState(AppLifecycleState state) {
    if (state == AppLifecycleState.resumed) {
      _initializeCamera();
    }
  }

  Future<void> _initializeCamera() async {
    setState(() => _isBusy = true);

    try {
      final textureId = await _channel.invokeMethod<int>('initPreview');
      final capabilities = await _channel.invokeMethod<Map<dynamic, dynamic>>(
        'getCapabilities',
        {'lensFacing': _lensFacing},
      );

      if (capabilities != null && mounted) {
        final resolutions = (capabilities['resolutions'] as List<dynamic>?)
            ?.map((e) => e.toString())
            .toList() ?? ['1920x1080', '1280x720', '640x480'];

        setState(() {
          _previewTextureId = textureId;
          _availableResolutions = resolutions;
          _selectedResolution = resolutions.contains('1920x1080') ? '1920x1080' : resolutions.first;
          _minIso = capabilities['minIso'] as int? ?? 100;
          _maxIso = capabilities['maxIso'] as int? ?? 3200;
          _minShutterSpeed = capabilities['minShutterSpeed'] as int? ?? 1;
          _maxShutterSpeed = capabilities['maxShutterSpeed'] as int? ?? 33000;
          _minZoom = (capabilities['minZoom'] as num?)?.toDouble() ?? 1.0;
          _maxZoom = (capabilities['maxZoom'] as num?)?.toDouble() ?? 10.0;
          _currentIso = _currentIso.clamp(_minIso, _maxIso);
          _currentShutterSpeed = _currentShutterSpeed.clamp(_minShutterSpeed, _maxShutterSpeed);
          _currentZoom = _currentZoom.clamp(_minZoom, _maxZoom);
        });

        await _applySettings();
        
        if (mounted) {
          setState(() => _status = 'Ready');
        }
      }
    } catch (e) {
      debugPrint('Initialize camera error: $e');
      if (mounted) {
        setState(() => _status = 'Error: $e');
      }
    } finally {
      if (mounted) {
        setState(() => _isBusy = false);
      }
    }
  }

  Future<void> _applySettings() async {
    if (_isBusy || _isRecording) return;

    try {
      final parts = _selectedResolution.split('x');
      final width = int.parse(parts[0]);
      final height = int.parse(parts[1]);

      debugPrint('Applying settings - lensFacing: $_lensFacing, manualMode: $_isManualMode');

      await _channel.invokeMethod('applySettings', {
        'lensFacing': _lensFacing,
        'width': width,
        'height': height,
        'iso': _currentIso,
        'shutterSpeed': _currentShutterSpeed,
        'zoom': _currentZoom,
        'flashMode': _flashMode,
        'focusMode': _focusMode,
        'whiteBalance': _whiteBalance,
        'manualMode': _isManualMode,
      });
    } catch (e) {
      debugPrint('Apply settings error: $e');
    }
  }

  Future<void> _switchCamera() async {
    if (_isBusy || _isRecording) return;

    setState(() {
      _isBusy = true;
      _status = 'Switching camera...';
      _lensFacing = _lensFacing == 'back' ? 'front' : 'back';
    });

    try {
      // Apply settings with new lens facing
      await _applySettings();
      
      if (mounted) {
        setState(() {
          _status = 'Ready';
          _isBusy = false;
        });
      }
    } catch (e) {
      debugPrint('Switch camera error: $e');
      if (mounted) {
        setState(() {
          _status = 'Switch failed';
          _isBusy = false;
          // Revert lens facing on error
          _lensFacing = _lensFacing == 'back' ? 'front' : 'back';
        });
      }
    }
  }

  Future<void> _toggleFlash() async {
    final modes = ['off', 'on', 'auto', 'torch'];
    final currentIndex = modes.indexOf(_flashMode);
    final nextMode = modes[(currentIndex + 1) % modes.length];

    setState(() => _flashMode = nextMode);
    await _applySettings();
  }

  Future<void> _startRecording() async {
    if (_isRecording || _isBusy) return;

    setState(() {
      _isBusy = true;
      _status = 'Starting recording...';
    });

    try {
      await _channel.invokeMethod('startRecording');
      
      if (mounted) {
        setState(() {
          _isRecording = true;
          _recordingSeconds = 0;
          _status = 'Recording';
          _isBusy = false;
        });

        _recordingTimer = Timer.periodic(const Duration(seconds: 1), (timer) {
          if (mounted) {
            setState(() => _recordingSeconds++);
          }
        });
      }
    } catch (e) {
      if (mounted) {
        setState(() {
          _status = 'Recording failed: $e';
          _isBusy = false;
        });
      }
    }
  }

  Future<void> _stopRecording() async {
    if (!_isRecording || _isBusy) return;

    _recordingTimer?.cancel();
    
    setState(() {
      _isBusy = true;
      _status = 'Stopping...';
    });

    try {
      final result = await _channel.invokeMethod<Map<dynamic, dynamic>>('stopRecording');
      
      if (mounted) {
        setState(() {
          _isRecording = false;
          _lastVideoPath = result?['videoPath'] as String?;
          _status = 'Video saved';
          _isBusy = false;
        });
      }
    } catch (e) {
      if (mounted) {
        setState(() {
          _isRecording = false;
          _status = 'Stop failed: $e';
          _isBusy = false;
        });
      }
    }
  }

  Future<void> _playLastVideo() async {
    if (_lastVideoPath == null) return;

    try {
      await _channel.invokeMethod('playVideo', {'path': _lastVideoPath});
    } catch (e) {
      if (mounted) {
        setState(() => _status = 'Playback failed: $e');
      }
    }
  }

  String _formatTime(int seconds) {
    final minutes = seconds ~/ 60;
    final secs = seconds % 60;
    return '${minutes.toString().padLeft(2, '0')}:${secs.toString().padLeft(2, '0')}';
  }

  String _formatShutterSpeed(int microseconds) {
    if (microseconds >= 1000000) {
      return '${(microseconds / 1000000).toStringAsFixed(1)}s';
    } else if (microseconds >= 1000) {
      final fraction = 1000000 ~/ microseconds;
      return '1/$fraction';
    }
    return '$microseconds\u03BCs';
  }

  IconData _getFlashIcon() {
    switch (_flashMode) {
      case 'on':
        return Icons.flash_on;
      case 'auto':
        return Icons.flash_auto;
      case 'torch':
        return Icons.flashlight_on;
      default:
        return Icons.flash_off;
    }
  }

  Widget _buildPreview() {
    if (_previewTextureId == null) {
      return const Center(
        child: CircularProgressIndicator(color: Colors.white),
      );
    }

    return Texture(textureId: _previewTextureId!);
  }

  Widget _buildTopBar() {
    return SafeArea(
      child: Padding(
        padding: const EdgeInsets.all(16),
        child: Column(
          children: [
            // Status message
            if (_status.isNotEmpty && _status != 'Ready' && !_isRecording)
              Container(
                padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 6),
                margin: const EdgeInsets.only(bottom: 8),
                decoration: BoxDecoration(
                  color: Colors.black.withValues(alpha: 0.7),
                  borderRadius: BorderRadius.circular(16),
                  border: Border.all(color: Colors.white24),
                ),
                child: Text(
                  _status,
                  style: const TextStyle(fontSize: 12, color: Colors.white),
                ),
              ),
            Row(
              children: [
                // Flash control
                _buildIconButton(
                  icon: _getFlashIcon(),
                  onPressed: _isRecording ? null : _toggleFlash,
                  label: _flashMode.toUpperCase(),
                ),
                const Spacer(),
                // Resolution
                if (_availableResolutions.isNotEmpty)
                  _buildChip(_selectedResolution),
                if (_availableResolutions.isNotEmpty)
                  const SizedBox(width: 8),
                // Lens indicator
                _buildChip(_lensFacing.toUpperCase()),
              ],
            ),
          ],
        ),
      ),
    );
  }

  Widget _buildBottomControls() {
    return SafeArea(
      child: Column(
        mainAxisSize: MainAxisSize.min,
        children: [
          if (_showProMode && !_isRecording) _buildProControls(),
          Padding(
            padding: const EdgeInsets.all(16),
            child: Row(
              children: [
                // Gallery/Playback
                _buildIconButton(
                  icon: Icons.photo_library,
                  onPressed: _lastVideoPath != null ? _playLastVideo : null,
                ),
                const Spacer(),
                // Record button
                GestureDetector(
                  onTap: _isBusy ? null : (_isRecording ? _stopRecording : _startRecording),
                  child: Container(
                    width: 80,
                    height: 80,
                    decoration: BoxDecoration(
                      shape: BoxShape.circle,
                      border: Border.all(color: Colors.white, width: 4),
                    ),
                    child: Padding(
                      padding: const EdgeInsets.all(4),
                      child: Container(
                        decoration: BoxDecoration(
                          color: _isRecording ? Colors.red : Colors.white,
                          shape: _isRecording ? BoxShape.rectangle : BoxShape.circle,
                          borderRadius: _isRecording ? BorderRadius.circular(8) : null,
                        ),
                      ),
                    ),
                  ),
                ),
                const Spacer(),
                // Switch camera
                _buildIconButton(
                  icon: Icons.cameraswitch,
                  onPressed: _isRecording ? null : _switchCamera,
                ),
              ],
            ),
          ),
          // Mode selector
          Padding(
            padding: const EdgeInsets.only(bottom: 16),
            child: Row(
              mainAxisAlignment: MainAxisAlignment.center,
              children: [
                _buildModeChip('AUTO', !_showProMode, () async {
                  if (_isRecording || _isBusy) return;
                  setState(() {
                    _showProMode = false;
                    _isManualMode = false;
                  });
                  await _applySettings();
                }),
                const SizedBox(width: 12),
                _buildModeChip('PRO', _showProMode, () async {
                  if (_isRecording || _isBusy) return;
                  setState(() {
                    _showProMode = true;
                    _isManualMode = true;
                  });
                  await _applySettings();
                }),
              ],
            ),
          ),
        ],
      ),
    );
  }

  Widget _buildProControls() {
    return Container(
      margin: const EdgeInsets.symmetric(horizontal: 16, vertical: 8),
      padding: const EdgeInsets.all(16),
      decoration: BoxDecoration(
        color: Colors.black.withValues(alpha: 0.8),
        borderRadius: BorderRadius.circular(20),
        border: Border.all(color: Colors.white24),
      ),
      child: Column(
        children: [
          // ISO Control
          _buildSlider(
            label: 'ISO',
            value: _currentIso.toDouble(),
            min: _minIso.toDouble(),
            max: _maxIso.toDouble(),
            divisions: (_maxIso - _minIso) ~/ 50,
            valueText: _currentIso.toString(),
            onChanged: (value) {
              setState(() => _currentIso = value.round());
              _applySettings();
            },
          ),
          const SizedBox(height: 16),
          // Shutter Speed Control
          _buildSlider(
            label: 'Shutter',
            value: _currentShutterSpeed.toDouble(),
            min: _minShutterSpeed.toDouble(),
            max: _maxShutterSpeed.toDouble(),
            divisions: 100,
            valueText: _formatShutterSpeed(_currentShutterSpeed),
            onChanged: (value) {
              setState(() => _currentShutterSpeed = value.round());
              _applySettings();
            },
          ),
          const SizedBox(height: 16),
          // Zoom Control
          _buildSlider(
            label: 'Zoom',
            value: _currentZoom,
            min: _minZoom,
            max: _maxZoom,
            divisions: ((_maxZoom - _minZoom) * 10).round(),
            valueText: '${_currentZoom.toStringAsFixed(1)}x',
            onChanged: (value) {
              setState(() => _currentZoom = value);
              _applySettings();
            },
          ),
          const SizedBox(height: 16),
          // White Balance
          Wrap(
            spacing: 8,
            children: [
              _buildWBChip('Auto', 'auto'),
              _buildWBChip('Day', 'daylight'),
              _buildWBChip('Cloudy', 'cloudy'),
              _buildWBChip('Tungsten', 'tungsten'),
              _buildWBChip('Fluor', 'fluorescent'),
            ],
          ),
        ],
      ),
    );
  }

  Widget _buildSlider({
    required String label,
    required double value,
    required double min,
    required double max,
    required int divisions,
    required String valueText,
    required ValueChanged<double> onChanged,
  }) {
    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Row(
          mainAxisAlignment: MainAxisAlignment.spaceBetween,
          children: [
            Text(
              label,
              style: const TextStyle(
                fontSize: 14,
                fontWeight: FontWeight.w600,
                color: Colors.white,
              ),
            ),
            Container(
              padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 4),
              decoration: BoxDecoration(
                color: Colors.blue.withValues(alpha: 0.3),
                borderRadius: BorderRadius.circular(12),
              ),
              child: Text(
                valueText,
                style: const TextStyle(
                  fontSize: 13,
                  fontWeight: FontWeight.bold,
                  color: Colors.white,
                ),
              ),
            ),
          ],
        ),
        SliderTheme(
          data: SliderThemeData(
            activeTrackColor: Colors.blue,
            inactiveTrackColor: Colors.white24,
            thumbColor: Colors.white,
            overlayColor: Colors.blue.withValues(alpha: 0.3),
            trackHeight: 3,
          ),
          child: Slider(
            value: value.clamp(min, max),
            min: min,
            max: max,
            divisions: divisions,
            onChanged: onChanged,
          ),
        ),
      ],
    );
  }

  Widget _buildWBChip(String label, String value) {
    final isSelected = _whiteBalance == value;
    return GestureDetector(
      onTap: () {
        setState(() => _whiteBalance = value);
        _applySettings();
      },
      child: Container(
        padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 8),
        decoration: BoxDecoration(
          color: isSelected ? Colors.blue : Colors.white.withValues(alpha: 0.1),
          borderRadius: BorderRadius.circular(20),
          border: Border.all(
            color: isSelected ? Colors.blue : Colors.white24,
          ),
        ),
        child: Text(
          label,
          style: TextStyle(
            fontSize: 12,
            fontWeight: FontWeight.w600,
            color: isSelected ? Colors.white : Colors.white70,
          ),
        ),
      ),
    );
  }

  Widget _buildModeChip(String label, bool isSelected, Future<void> Function() onTap) {
    return GestureDetector(
      onTap: (_isRecording || _isBusy) ? null : () => onTap(),
      child: Container(
        padding: const EdgeInsets.symmetric(horizontal: 24, vertical: 10),
        decoration: BoxDecoration(
          color: isSelected ? Colors.blue : Colors.transparent,
          borderRadius: BorderRadius.circular(20),
          border: Border.all(
            color: isSelected ? Colors.blue : Colors.white54,
            width: 2,
          ),
        ),
        child: Text(
          label,
          style: TextStyle(
            fontSize: 14,
            fontWeight: FontWeight.bold,
            color: isSelected ? Colors.white : Colors.white70,
          ),
        ),
      ),
    );
  }

  Widget _buildIconButton({
    required IconData icon,
    VoidCallback? onPressed,
    String? label,
  }) {
    return Column(
      mainAxisSize: MainAxisSize.min,
      children: [
        Container(
          decoration: BoxDecoration(
            color: Colors.black.withValues(alpha: 0.5),
            shape: BoxShape.circle,
          ),
          child: IconButton(
            icon: Icon(icon, color: Colors.white),
            onPressed: onPressed,
            iconSize: 28,
          ),
        ),
        if (label != null) ...[
          const SizedBox(height: 4),
          Text(
            label,
            style: const TextStyle(
              fontSize: 10,
              color: Colors.white,
              fontWeight: FontWeight.w600,
            ),
          ),
        ],
      ],
    );
  }

  Widget _buildChip(String text) {
    return Container(
      padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 6),
      decoration: BoxDecoration(
        color: Colors.black.withValues(alpha: 0.5),
        borderRadius: BorderRadius.circular(16),
        border: Border.all(color: Colors.white24),
      ),
      child: Text(
        text,
        style: const TextStyle(
          fontSize: 12,
          fontWeight: FontWeight.w600,
          color: Colors.white,
        ),
      ),
    );
  }

  Widget _buildRecordingIndicator() {
    if (!_isRecording) return const SizedBox.shrink();

    return SafeArea(
      child: Padding(
        padding: const EdgeInsets.all(16),
        child: Row(
          mainAxisAlignment: MainAxisAlignment.center,
          children: [
            Container(
              padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 8),
              decoration: BoxDecoration(
                color: Colors.red,
                borderRadius: BorderRadius.circular(20),
              ),
              child: Row(
                children: [
                  Container(
                    width: 12,
                    height: 12,
                    decoration: const BoxDecoration(
                      color: Colors.white,
                      shape: BoxShape.circle,
                    ),
                  ),
                  const SizedBox(width: 8),
                  Text(
                    _formatTime(_recordingSeconds),
                    style: const TextStyle(
                      fontSize: 16,
                      fontWeight: FontWeight.bold,
                      color: Colors.white,
                    ),
                  ),
                ],
              ),
            ),
          ],
        ),
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      backgroundColor: Colors.black,
      body: Stack(
        fit: StackFit.expand,
        children: [
          _buildPreview(),
          Column(
            children: [
              _buildTopBar(),
              const Spacer(),
              _buildBottomControls(),
            ],
          ),
          _buildRecordingIndicator(),
        ],
      ),
    );
  }
}
