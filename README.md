# RDX CAMERA PRO

**Package Name:** `com.rdx.camerapro`  
**Language:** Kotlin | **UI:** Dark DSLR Material 3 | **Engine:** CameraX + Camera2 Interop + Google ML Kit AI

## Features
- **PHOTO Mode:** 4:3, 16:9, 1:1, Full Screen, Max Resolution, HD/High Quality, HDR, Photo Flash, Front Screen Flash, Live Color Grading (Natural, Cinematic, Teal & Blue, Warm Film, Custom), AI Face Smooth & Pimple Reduction, Exposure/Brightness/Contrast/Saturation/Sharpness.
- **VIDEO Mode:** 720p, 1080p, 2K, 4K & Custom resolution (hardware-checked), 30/60/120 FPS (hardware-checked), Bitrate presets (4, 8, 12, 20, 40 Mbps), EIS/OIS stabilization, Manual ISO/Shutter/Focus/WB, Mic + Internal Audio capture support (Android 10+ MediaProjection), Recording timer.
- **PROTECT Mode (Portrait):** Real on-device **ML Kit Selfie Segmentation** DSLR background blur (OFF, Low, Medium, High + 0–100 slider), AI Face Smooth with skin texture preservation, Pimple reduction, Warmth/Contrast/Saturation/Sharpness, save Original + Edited versions.
- **Pro Controls & Overlays:** Auto/Manual Focus, Focus Lock, ISO, Shutter Speed, White Balance, Live Histogram, Zebra Exposure Stripes, Grid Lines, Level Indicator.
- **Smart Torch & Light:** Torch OFF / ON / AUTO (auto low-light detection), Photo Flash, Front Screen Flash.
- **Gallery & Storage:** Separate Photos / Videos / Original & Edited tabs, preview, delete, share, live storage meter & warning, save location toggle.
- **Pro Utilities:** Battery & Temperature warning, Camera Sensor Info viewer, Photo Timer, Volume Button Capture, Crash Protection.

## फोन से GitHub पर अपलोड करके APK कैसे बनाएं (No Computer Needed)

1. GitHub पर नया **Repository** बनाएं (नाम: `RDX-CAMERA-PRO`).
2. इस ZIP फाइल को फोन के **File Manager** से Extract करें।
   - **सबसे आसान तरीका (GitHub Codespaces):**
     - GitHub Browser (Chrome) में अपना नया Repo खोलें → **Code** → **Codespaces** → **Create codespace on main**.
     - खुले हुए टर्मिनल में ZIP फाइल ड्रैग/अपलोड करें (`Explorer` → right-click → Upload) और यह कमांड चलाएं:
       ```bash
       unzip RDX-CAMERA-PRO-GitHub-Ready.zip
       cp -r RDXCameraPro/. .
       rm -rf RDXCameraPro RDX-CAMERA-PRO-GitHub-Ready.zip
       git add .
       git commit -m "Initial RDX CAMERA PRO upload"
       git push origin main
       ```
3. Push होते ही **Actions** टैब में **Build RDX CAMERA PRO APK** अपने आप शुरू हो जाएगा।
4. हरा टिक (✓) आने के बाद उस run पर क्लिक करें और नीचे **Artifacts** से `RDX-CAMERA-PRO-debug-apk` डाउनलोड करके ZIP से APK निकालें और फोन में इंस्टॉल करें।

## Local Android Studio Build
Open the folder in Android Studio Iguana/Jellyfish/Koala+, let Gradle sync, and click **Run** or **Build → Build APK(s)**.
