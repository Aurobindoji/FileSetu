# FileSetu

**हिंदी** · [English](#english)

PC ↔ मोबाइल फ़ाइल ट्रांसफ़र, बिना internet। फ़ोन पर ऐप एक छोटा web server चलाता है। PC पर कुछ install नहीं करना,
सिर्फ़ browser (Chrome / Edge / Firefox) चाहिए। फ़ोन के Hotspot, एक ही Wi-Fi, या USB tethering से चलता है।

**डाउनलोड:** [Releases](../../releases) → `FileSetu-x.y.z.apk` (Android 8.0 या नया)

## इस्तेमाल
1. PC को फ़ोन के Hotspot से जोड़ें (या दोनों एक Wi-Fi पर, या USB cable + USB tethering)।
2. ऐप में **शुरू करें** दबाएँ।
3. PC के browser में ऐप पर दिखा पता (जैसे `http://192.168.43.1:8080`) खोलें और PIN डालें।
4. **PC → फ़ोन:** फ़ाइलें या पूरे folder page पर छोड़ें, या screenshot Ctrl+V करें। फ़ोन पर एक बार **स्वीकार करें**
   दबाएँ। फ़ाइलें `Download/FileSetu` में सेव होती हैं।
5. **फ़ोन → PC:** ऐप में **+ फ़ाइलें चुनें**, या किसी भी ऐप में Share → FileSetu; फिर PC page से डाउनलोड करें।

## खूबियाँ
- दोनों तरफ़ फ़ाइलें, कई एक साथ, progress और speed के साथ; सब एक ZIP में
- **टूटा ट्रांसफ़र वहीं से आगे:** Wi-Fi टूटने पर भेजी जा रही फ़ाइल अपने आप वहीं से चलती है; डाउनलोड browser से फिर चलाएँ
- **एक सवाल, सब फ़ाइलें:** PC एक साथ जितनी फ़ाइलें भेजे, फ़ोन एक ही बार पूछता है, और PC सिर्फ़ वही फ़ाइलें भेज सकता है
- भेजने से पहले जाँच कि फ़ोन में जगह है
- टेक्स्ट / लिंक दोनों तरफ़
- **माप-पुस्तिका (MB) रजिस्टर:** किसे कौन सी MB दी, कब वापस मिली; 4 अंकों का PIN, हस्ताक्षर और फ़ोटो; WhatsApp रसीद;
  Excel और प्रिंट; बाद में बदली गई प्रविष्टि पर निशान
- **पूरा बैकअप:** हस्ताक्षर और फ़ोटो सहित एक ZIP; साथ में पिछले 7 दिनों की अपने-आप बनी copy
- **सुरक्षा:** PIN, जुड़े PC की सूची और "सब हटाएँ", वैकल्पिक HTTPS, 15 मिनट काम न होने पर अपने आप बंद
- हिंदी / English, लाइट / डार्क, चलते background, त्योहार वाले icon (बंद किए जा सकते हैं)
- कोई account, cloud, विज्ञापन या tracking नहीं। ऐप internet का उपयोग सिर्फ़ रोज़ एक बार GitHub पर नया version देखने के
  लिए करता है, और यह सेटिंग्स में बंद हो सकता है।

## सुझाव
- Hotspot या USB पर फ़ोन का mobile data बंद रखें, ताकि PC उसका data न खाए; ट्रांसफ़र फिर भी चलेगा।
- बड़ी फ़ाइलों के लिए ऐप की सेटिंग्स में बैटरी optimization बंद करें।
- कुछ दफ़्तरी Wi-Fi डिवाइसों को आपस में जुड़ने नहीं देते; तब Hotspot इस्तेमाल करें।
- फ़ोन बदलने से पहले ⚙ सेटिंग्स → बैकअप → **पूरा बैकअप** बनाकर कहीं और रखें।

---

## English

PC ↔ Android file transfer without internet. The phone app runs a small web server; the PC installs nothing and only
needs a browser. Works over the phone's hotspot, the same Wi-Fi, or USB tethering.

**Download:** [Releases](../../releases) → `FileSetu-x.y.z.apk` (Android 8.0 or newer)

### Usage
1. Connect the PC to the phone's hotspot (or put both on the same Wi-Fi, or use USB tethering).
2. Tap **Start** in the app.
3. Open the address shown in the app in the PC's browser and enter the PIN.
4. **PC → phone:** drop files or whole folders on the page, or paste a screenshot. Tap **Accept** once on the phone.
   They are saved in `Download/FileSetu`.
5. **Phone → PC:** tap **+ Choose files**, or Share → FileSetu from any app; then download on the PC page.

### Features
- Files both ways, many at once, with progress and speed; everything as one ZIP
- **Goes on where it broke off:** a sent file continues by itself after a Wi-Fi break; a download can be resumed in the browser
- **One question for all files** the PC sends together; the PC can then send exactly those files and nothing else
- Checks the free space on the phone before anything is sent
- Text and links both ways
- **Measurement Book (MB) register:** who has which book and since when, with a 4-digit PIN, signature and photo; receipts,
  Excel, printing; entries changed later are marked
- **Complete backup** as one ZIP with signatures and photos, plus automatic copies of the last 7 days
- **Safety:** PIN with growing waiting times, a list of connected PCs with "Disconnect", optional HTTPS, stops after 15 idle minutes
- Hindi / English, light / dark, animated backgrounds, festival icons (can be turned off)
- No account, cloud, ads or tracking. The app uses the internet only to look for a new version on GitHub once a day, and
  that can be turned off in the settings.

### Building from source
Needs JDK 17+, the Android SDK (platform 36) and Gradle 8.14.

```
gradle testDebugUnitTest
gradle assembleRelease
```

For a signed release put a `keystore.properties` file in the project root with `storeFile`, `storePassword`, `keyAlias`
and `keyPassword`; without it the APK is unsigned.

To try the PC page without a phone, set the environment variable `FILESETU_DEV_SECONDS` to e.g. `600` and run
`gradle testDebugUnitTest --tests "*DevServer*" --rerun`. It starts the app's real server on this PC and writes the
address and PIN to `app/build/dev-server.txt`.

### How it is built
- `transfer/` the web server (Ktor) and everything about files. `TransferServer`, `UploadDesk`, `TransferRepository` and
  `PinGuard` know nothing about Android, so the tests run the real server.
- `mb/` the register: `MbRepository` (files, backups), `MbState` (who has what), `MbExporter` (receipt, Excel, print).
- `ui/`, `theme/` the screens (Compose). `assets/web/` the PC page, plain HTML, CSS and JavaScript.

## License
GPL-3.0 — see [LICENSE](LICENSE).
