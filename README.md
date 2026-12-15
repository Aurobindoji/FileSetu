# FileSetu

**हिंदी** · [English](#english)

PC ↔ मोबाइल फ़ाइल ट्रांसफ़र, बिना internet। फ़ोन पर ऐप एक छोटा web server चलाता है। PC पर कुछ install नहीं
करना, सिर्फ़ browser (Chrome / Edge) चाहिए। फ़ोन के Hotspot, एक ही Wi-Fi, या USB tethering से चलता है।

**डाउनलोड:** [Releases](../../releases) → `FileSetu-x.y.z.apk` (Android 8.0 या नया)

## इस्तेमाल
1. PC को फ़ोन के Hotspot से जोड़ें (या दोनों एक Wi-Fi पर, या USB cable + USB tethering)।
2. ऐप में **चालू करें** दबाएँ।
3. PC के browser में ऐप पर दिखा पता (जैसे `http://192.168.43.1:8080`) खोलें और PIN डालें।
4. **PC → फ़ोन:** फ़ाइलें page पर खींचकर छोड़ें। फ़ोन में `Download/FileSetu` में सेव होती हैं।
5. **फ़ोन → PC:** ऐप में **+ फ़ाइल चुनें**, या किसी भी ऐप में Share → FileSetu; फिर PC page से डाउनलोड करें।

## खूबियाँ
- दोनों तरफ़ फ़ाइलें, कई एक साथ, लाइव progress व speed के साथ; सब फ़ाइलें एक ZIP में
- **रियल-टाइम PC सिंक (SSE) व इनकमिंग अलर्ट:** फ़ोन से फ़ाइल भेजते ही PC ब्राउज़र पर glowing अलर्ट एनिमेशन, नोटिफ़िकेशन चाइम (म्यूट टॉगल सहित) और blinking टैब टाइटल
- **PC → फ़ोन Accept / Reject सुरक्षा:** आपकी अनुमति के बिना कोई फ़ाइल मोबाइल में सेव नहीं होती (हेड्स-अप नोटिफ़िकेशन व इन-ऐप बटन)
- **फ़ाइल प्रकार बैज, पूरा फ़ोन पाथ, `Open path` व असली फ़ाइल कॉपी:** रंगीन बैज (`PDF`, `XLS`, `MP4`, `APK` आदि), पूरा फ़ोन स्टोरेज पाथ, सीधे फ़ोल्डर खोलने का विकल्प, और फ़ाइल को फ़ोल्डर/क्लिपबोर्ड में कॉपी या शेयर करने का मेन्यू
- WhatsApp, Telegram, Scanner, Gallery आदि से सीधे Share → **FileSetu** (Direct Share सहित)
- Text / link दोनों तरफ़ (नंबर, link, छोटा नोट)
- **Morphe स्टाइल Material You थीम व 12 एनिमेटेड बैकग्राउंड:** Dark / Light / System थीम, Pure Black AMOLED, और 60fps बैटरी-सेफ़ बैकग्राउंड (`Circles`, `Rings`, `Mesh`, `Space`, `Shapes`, `Snow`, `Grid`, `Particles`, `Lava lamp`, `Matrix` आदि) Parallax इफ़ेक्ट के साथ
- **माप-पुस्तिका (MB) लेन-देन रजिस्टर:** `My MB / Given Out / With Me` 3-बटन व्यू, `(दिए/कुल)` टैब काउंट, हर MB व व्यक्ति का पूरा इतिहास, डुप्लीकेट लेन-देन पर blinking चेतावनी व अलर्ट साउंड, 4-अंकीय PIN + डिजिटल हस्ताक्षर + वैकल्पिक फ़ोटो, WhatsApp/SMS रसीद, फ़ोन PIN सुरक्षा, PC पर दिखाने/छिपाने का प्राइवेसी टॉगल, और इन-ऐप Excel (CSV) / प्रिंट PDF / JSON बैकअप व रीस्टोर
- PIN से सुरक्षा; 15 मिनट निष्क्रिय रहने पर server अपने-आप बंद; बैटरी अलर्ट को आज या हमेशा के लिए छुपाने का विकल्प
- टूटा download फिर से शुरू (HTTP Range सपोर्ट)
- **त्योहार वाले icon:** होली, दिवाली, ईद, क्रिसमस और नए साल पर (एक दिन पहले और त्योहार के दिन) ऐप का icon अपने-आप त्योहार वाला हो जाता है, बिना internet के, फिर सामान्य हो जाता है।
- हिंदी / English, आई फ़ाइलों की history, कोई internet, cloud या account नहीं — डेटा आपके नेटवर्क से बाहर नहीं जाता

## सुझाव
- Hotspot या USB पर फ़ोन का mobile data बंद रखें, ताकि PC उसका data न खाए; transfer फिर भी चलेगा।
- ऐप में "Battery setting खोलें" से battery optimization बंद करें, ताकि बड़ी फ़ाइल के समय फ़ोन transfer न रोके।
- कुछ दफ़्तरी Wi-Fi डिवाइसों को आपस में जुड़ने नहीं देते; तब Hotspot इस्तेमाल करें।

---

## English

PC ↔ Android file transfer without internet. The phone app runs a small web server; the PC installs nothing and
only needs a browser (Chrome / Edge). Works over the phone's hotspot, the same Wi-Fi, or USB tethering.

**Download:** [Releases](../../releases) → `FileSetu-x.y.z.apk` (Android 8.0 or newer)

### Usage
1. Connect the PC to the phone's hotspot (or put both on the same Wi-Fi, or use a USB cable + USB tethering).
2. Tap **Start** in the app.
3. Open the address shown in the app (e.g. `http://192.168.43.1:8080`) in the PC browser and enter the PIN.
4. **PC → phone:** drag files onto the page. They are saved on the phone in `Download/FileSetu`.
5. **Phone → PC:** tap **+ Choose files** in the app, or Share → FileSetu from any app; then download on the PC page.

### Features
- Files both ways, many at once, with live progress and speed; download all as one streaming ZIP
- **Real-time PC Sync (SSE) & Incoming Alert:** Instant glowing banner, alert chime (with mute toggle), flashing row, blinking browser tab title, and Cancel/Retry upload queue
- **PC → Phone Accept / Reject Approval:** High-priority heads-up notification & in-app prompt so nothing saves without permission
- **File Type Badges, Full Phone Paths, `Open path` & Real File Copy:** Color-coded badges (`PDF`, `XLS`, `MP4`, `APK`, etc.), full storage paths, direct folder opener, and Copy menu (copy file to folder, copy file to clipboard, share file, or copy name/path)
- Share directly to **FileSetu** from WhatsApp, Telegram, Scanners, Gallery, and File Managers (with Direct Share target)
- Text / links both ways (numbers, links, short notes)
- **Morphe-Style Material You Theme & 12 Animated Backgrounds:** Dark / Light / System modes, Pure Black AMOLED, and 60fps battery-safe backgrounds (`Circles`, `Rings`, `Mesh`, `Space`, `Shapes`, `Snow`, `Grid`, `Particles`, `Lava lamp`, `Matrix`, etc.) with tilt parallax
- **Measurement Book (MB) Handover Register:** Clean `My MB / Given Out / With Me` 3-button layout, live `(Given/Total)` tab badge, full MB & Person histories, duplicate handover blinking alert + chime, recipient 4-digit PIN + digital signature + optional photo proof, shareable receipts, Phone PIN admin lock, PC visibility privacy toggle, and in-app Excel (CSV) / Print PDF / JSON Backup & Restore
- PIN protection, 15-minute idle auto-stop, daily/permanent battery alert dismissal, resumable downloads (HTTP Range), Hindi / English
- **Festival icons:** around Holi, Diwali, Eid, Christmas and New Year (the day before and the day itself) the launcher icon changes to a festival version by itself, offline, and goes back afterwards.
- No internet, cloud or account — files never leave your local network

### Tips
- On hotspot or USB, turn off the phone's mobile data so the PC does not use it; transfers still work.
- Use "Open battery setting" in the app to turn off battery optimization, so big transfers are not paused.
- Some office Wi-Fi networks block device-to-device traffic; use the hotspot then.

### Building from source
Needs JDK 17+, the Android SDK (platform 36) and Gradle 8.14.

```
gradle assembleRelease
```

For a signed release build, put a `keystore.properties` file in the project root with `storeFile`, `storePassword`,
`keyAlias` and `keyPassword`; without it Gradle builds an unsigned APK. To try the PC page without a phone, run
`python tools/mock_server.py` and open http://localhost:8765 (PIN 1234).

## License
GPL-3.0 — see [LICENSE](LICENSE).
