# Pro Camera App - Samsung Style

A professional Flutter camera app with native Android Camera2 API implementation, featuring Samsung Camera-style UI and full manual controls.

## ✨ Features

### Professional Manual Controls
- ✅ **Manual ISO** - 100 to 3200 (device-dependent)
- ✅ **Manual Shutter Speed** - 1μs to 33ms with 1/125, 1/60 display format
- ✅ **Zoom Control** - 1.0x to 10.0x smooth digital/optical zoom
- ✅ **Flash Modes** - Off, On, Auto, Torch with cycle control
- ✅ **White Balance** - Auto, Daylight, Cloudy, Tungsten, Fluorescent
- ✅ **Focus Modes** - Auto focus and manual focus lock

### Samsung-Style UI
- ✅ **Clean Interface** - Minimal, professional design
- ✅ **Pro Mode** - Full manual control panel
- ✅ **Auto Mode** - Automatic settings for easy use
- ✅ **Recording Timer** - Real-time recording duration display
- ✅ **Smooth Transitions** - No red screen errors during camera switch
- ✅ **Visual Feedback** - Clear indicators for all settings

### Core Features
- ✅ **Native Camera2 API** - Full hardware control
- ✅ **High-Quality Video** - 1080p/720p/480p recording
- ✅ **Audio Recording** - Built-in microphone support
- ✅ **Front & Back Camera** - Seamless switching
- ✅ **Gallery Integration** - Automatic video saving

## 🎥 Screenshots

### Auto Mode
- Large record button
- Simple controls
- Automatic settings

### Pro Mode
- Manual ISO slider
- Shutter speed control
- Zoom control
- White balance presets
- All professional controls

## 🚀 Quick Start

### 1. Install Dependencies
```bash
flutter pub get
```

### 2. Run on Android Device
```bash
flutter run
```

**Note**: Physical device required (camera features don't work in emulators)

### 3. Grant Permissions
When prompted, grant:
- 📷 Camera access
- 🎤 Microphone access
- 💾 Storage access

## 📱 Usage

### Auto Mode (Easy)
1. Open app (defaults to Auto mode)
2. Tap white circle to start recording
3. Tap red square to stop
4. Video saved automatically

### Pro Mode (Advanced)
1. Tap "PRO" chip at bottom
2. Adjust ISO for light sensitivity
3. Adjust Shutter for exposure time
4. Adjust Zoom for framing
5. Select White Balance preset
6. Tap record button

### Controls
- **Flash**: Tap flash icon (top left) to cycle modes
- **Switch Camera**: Tap switch icon (bottom right)
- **Gallery**: Tap gallery icon (bottom left) to view last video
- **Mode**: Tap AUTO/PRO chips to switch modes

## 🔧 Technical Details

### Native Implementation
- **Camera2 API**: Full hardware control
- **MediaRecorder**: High-quality video encoding
- **SurfaceTexture**: Hardware-accelerated preview
- **MethodChannel**: Flutter-Native communication

### Video Specs
- **Resolution**: 1920x1080 (configurable)
- **Codec**: H.264
- **Bitrate**: 10 Mbps
- **Frame Rate**: 30 FPS
- **Audio**: AAC, 128 kbps, 44.1 kHz

### Manual Controls
- **ISO**: Direct sensor sensitivity control
- **Shutter**: Exposure time in microseconds
- **Zoom**: Digital/optical zoom ratio
- **White Balance**: Color temperature presets
- **Flash**: Hardware flash control

## 📋 Requirements

- Flutter SDK 3.9.2+
- Android 7.0+ (API 24+)
- Physical Android device
- Camera2 API support

## 🎯 Pro Tips

### Best Quality
- Use back camera
- Set ISO 400-800 in daylight
- Use 1/60 or 1/125 shutter speed
- Minimize zoom
- Pro Mode for full control

### Low Light
- Increase ISO to 1600-3200
- Slower shutter (1/30)
- Enable torch mode
- Lock focus on subject

### Outdoor
- ISO 100-200
- Fast shutter (1/250+)
- Daylight white balance
- Disable flash

## 🐛 Troubleshooting

### Flash Not Working
- Check device has flash hardware
- Front cameras typically don't have flash
- Try different flash modes

### Camera Switch Issues
- Don't switch during recording
- Wait for operations to complete
- Check permissions

### Recording Fails
- Check storage space
- Verify all permissions granted
- Try lower resolution

## 📚 Documentation

- [Samsung Camera Features](SAMSUNG_CAMERA_FEATURES.md) - Complete feature list
- [Build Instructions](BUILD_INSTRUCTIONS.md) - How to build the app
- [Quick Start](QUICK_START.md) - Getting started guide

## 🔒 Permissions

### Android
```xml
<uses-permission android:name="android.permission.CAMERA" />
<uses-permission android:name="android.permission.RECORD_AUDIO" />
<uses-permission android:name="android.permission.WRITE_EXTERNAL_STORAGE" />
```

## 🎨 UI Design

Inspired by Samsung Camera app:
- Clean, minimal interface
- Professional controls
- Smooth animations
- Intuitive layout
- Dark theme optimized

## 📊 Performance

- Hardware-accelerated rendering
- Efficient resource management
- Smooth 30 FPS preview
- Low battery impact in Auto mode
- ~100 MB per minute at 1080p

## 🚧 Known Limitations

- Android only (iOS requires separate implementation)
- Manual controls require Camera2 API support
- Some budget devices have limited manual control
- Emulators not supported

## 🔮 Future Enhancements

- [ ] Photo capture mode
- [ ] HDR video recording
- [ ] Slow motion (120/240 FPS)
- [ ] Time-lapse recording
- [ ] Grid overlay
- [ ] Level indicator
- [ ] Histogram display
- [ ] RAW photo capture

## 📄 License

This project is for educational purposes.

## 🤝 Contributing

Contributions welcome! Please read contributing guidelines first.

## 📞 Support

For issues and questions:
1. Check documentation
2. Review troubleshooting guide
3. Open an issue on GitHub

---

**Note**: This app uses native Camera2 API for full hardware control. Manual ISO and shutter speed controls work on devices that support Camera2 API (Android 7.0+).
