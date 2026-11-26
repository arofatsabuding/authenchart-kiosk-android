# AuthenChart Kiosk — Android

แอป Kiosk เปิด webapp แบบเต็มจอบนแท็บเล็ตหรือมือถือ Android 7.0 ขึ้นไป ทำงานเหมือน [เวอร์ชัน Windows](https://github.com/arofatsabuding/authenchart-kiosk-windows)

- เปิดเว็บเต็มจอ ซ่อนแถบสถานะและปุ่มนำทาง (immersive) ค่าเริ่มต้น `https://www.authenchart.com`
- **เมนูผู้ดูแล:** แตะ**ด้านบนกลางจอ** เมนูจะขึ้นมา หน้าตาเหมือนเวอร์ชัน Windows เพราะใช้ `overlay.js` ไฟล์เดียวกัน
  - ⚙️ ตั้งค่า: URL, PIN ผู้ดูแล, เต็มจอ, ปิดซูม และเปิดอัตโนมัติเมื่อเปิดเครื่อง
  - 🗗 ยกเลิกเต็มจอ / 🗕 ย่อโปรแกรม / 🏠 กลับหน้าแรก / ⏻ ปิดโปรแกรม
  - ⬆️ อัปเดต / 🔄 ตรวจสอบอัปเดต จาก GitHub Releases
- **popup:** `window.open()` และลิงก์ `target=_blank` เปิดเป็นหน้าต่างในแอป มีปุ่ม "✕ ปิดหน้าต่างนี้" ใช้ cookie ชุดเดียวกับหน้าหลัก และหน้าเว็บสั่งปิดเองได้
- **เปิดอัตโนมัติเมื่อเปิดเครื่อง** (ค่าเริ่มต้นเปิด) และเปิดใหม่เองหลังอัปเดตเสร็จ
- จอไม่ดับเองระหว่างเปิดแอป ปุ่มย้อนกลับใช้ย้อนหน้าเว็บ แต่ไม่ออกจากแอป และเปิดได้ทีละหน้าจอ
- หน้าเว็บเรียก AuthenAPI (Android) ที่ `http://127.0.0.1:9333` ได้

## ติดตั้งครั้งแรก

1. **[ดาวน์โหลด AuthenChartKiosk.apk](https://github.com/arofatsabuding/authenchart-kiosk-android/releases/latest/download/AuthenChartKiosk.apk)** แล้วเปิดไฟล์ ระบบอาจให้กดอนุญาต "ติดตั้งแอปที่ไม่รู้จัก" ให้เบราว์เซอร์หรือแอปจัดการไฟล์ก่อน
2. เปิดแอป แตะด้านบนกลางจอ แล้วเข้า ⚙️ ตั้งค่า กด **บันทึก** หนึ่งครั้ง แอปจะพาไปหน้าขอสิทธิ์ **"แสดงทับแอปอื่น"** ให้เปิดสิทธิ์นี้
   - Android 10 ขึ้นไปบังคับต้องมีสิทธิ์นี้ แอปถึงจะเปิดเองตอนเปิดเครื่องได้
3. แนะนำให้ตั้ง **PIN ผู้ดูแล** ลูกค้าจะได้เปิดเมนูไม่ได้

อัปเดตครั้งแรกผ่านเมนู ระบบจะพาไปหน้า **"อนุญาตจากแหล่งที่มานี้"** ให้เปิดให้ AuthenChart Kiosk แล้วกดอัปเดตอีกครั้ง

## โครงสร้าง

- `app/src/main/java/com/authenchart/kiosk/`
  - `MainActivity.java`: WebView เต็มจอ, popup และ `KioskBridge` (ฟังก์ชันชื่อเดียวกับ `KioskApi` ของ Windows)
  - `KioskConfig.java`: ค่าตั้งค่า (SharedPreferences, ชื่อ key เดียวกับ Windows)
  - `Updater.java`: เช็คและดาวน์โหลดเวอร์ชันใหม่จาก GitHub Releases แล้วเปิดหน้าติดตั้งของระบบ
  - `BootReceiver.java`: เปิดแอปเองหลังเปิดเครื่องและหลังอัปเดต
  - `ApkProvider.java`: ส่งไฟล์ APK ให้ตัวติดตั้งของระบบ
- `app/src/main/assets/overlay.js`: เมนูผู้ดูแล ดัดแปลงจาก py-kiosk-windows (ต่างกันแค่ข้อความตอนอัปเดต) ถ้าแก้เมนู ให้แก้ทั้งสองที่
- `app/src/main/assets/bridge.js`: สร้าง `window.pywebview.api` ให้ `overlay.js` เรียกฝั่ง Java ได้เหมือนบน Windows

## Build APK (Docker)

ใช้ image `kivy/buildozer` และ volume ชุดเดียวกับแอป AuthenAPI (Android) เพราะมี Android SDK และ JDK 17 อยู่แล้ว

```powershell
docker run --rm -v "C:/Users/User/Desktop/py-print/py-kiosk-android:/src" `
  -v "C:/Users/User/Desktop/py-print/android-keystore:/root/.android" `
  -v authenapi-work:/work -v authenapi-home:/root/.buildozer `
  --entrypoint bash kivy/buildozer:latest /src/.build_docker.sh
```

ได้ไฟล์ `bin/AuthenChartKiosk.apk`

> ⚠️ APK เซ็นด้วยกุญแจถาวรใน `android-keystore/debug.keystore` ตัวเดียวกับแอป AuthenAPI ถ้ากุญแจหายหรือเปลี่ยน เครื่องลูกค้าจะติดตั้งทับเวอร์ชันเดิมไม่ได้ ห้ามเอากุญแจขึ้น git

### ปล่อยเวอร์ชันใหม่

1. แก้ `versionCode` (+1) และ `versionName` ใน `app/build.gradle`
2. build แล้วสร้าง GitHub release tag `v<versionName>` แนบไฟล์ `bin/AuthenChartKiosk.apk`

ชื่อไฟล์ต้องเป็น `AuthenChartKiosk.apk` เป๊ะ และ tag ต้องมีเลขสูงกว่าเวอร์ชันในเครื่อง ระบบอัปเดตถึงจะเห็น
