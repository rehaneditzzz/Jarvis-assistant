# 🤖 Jarvis AI — Voice Assistant (Android APK)

Tumhara khud ka advanced voice-controlled Jarvis. Bolo **"Hey Jarvis"**, Jarvis sunega,
Gemini (Google AI) se samjhenga aur phone par asal kaam karega — app kholna, call lagana,
WhatsApp/SMS bhejna, alarm, web search, screen control, wagera.

## 📱 Phone par kaise chalega (2 free API keys chahiye)

APK me koi API key pehle se nahi dalti (safe rahe isliye). App kholkar **"Enter API Keys"**
button me ye 2 keys daal dena — dono FREE hain:

### 1) Google Gemini API Key (Jarvis ka "dimaag")
1. Browser me kholo: https://aistudio.google.com/app/apikey
2. Google account se login karo
3. **"Create API key"** dabao → key copy karo
4. Jarvis app me **Enter API Keys** → Gemini box me paste karo → Save

### 2) Picovoice Access Key ("Hey Jarvis" sunne ke liye)
1. Browser me kholo: https://console.picovoice.ai
2. Free signup/login karo
3. Dashboard par tumhari **AccessKey** dikhegi → copy karo
4. Jarvis app me **Enter API Keys** → Picovoice box me paste karo → Save

> Note: Built-in Porcupine "Jarvis" keyword use hota hai, isliye "Hey Jarvis" bolne par
> bhi detect ho jata hai. Agar exactly "Hey Jarvis" phrase hi chahiye, to Picovoice
> Console me custom keyword train karke `.ppn` file phone ke
> `Android/data/com.jarvis.assistant/files/hey_jarvis.ppn` par rakh sakte ho — app
> auto usi ko use karega.

## 🎤 Pehli baar setup (2 minute)

1. APK install karo (install ke time "unknown sources allow" manga to Allow kar do — ye tumhara khud ka banaya app hai).
2. App kholo → **Enter API Keys** → dono keys daal kar **Save** karo.
3. **START JARVIS** dabao → Mic permission **Allow** karo.
4. Upar wala **"Enable Accessibility (for full control)"** button dabao →
   list me **Jarvis AI** select karo → **On** karo → Allow.
   (Isse Jarvis screen par tap/scroll/back/home jaise kaam kar sakta hai.)
5. Bas! Ab bolo: **"Hey Jarvis"** → Jarvis bolega "Yes?" → apna command bolo.

Example commands:
- "Hey Jarvis, YouTube kholo"
- "Hey Jarvis, Mom ko call karo"
- "Hey Jarvis, WhatsApp par Rahul ko message bhejo ki main late ho jaunga"
- "Hey Jarvis, subah 7 baje ka alarm lagao"
- "Hey Jarvis, Pune ka weather search karo"
- "Hey Jarvis, home chalo" / "screen par kya hai, padho"

## 🛠 APK kaise banega? (Cloud build — tumhare liye easy tareeka)

Is project me `.github/workflows/build-apk.yml` pehle se hai. Matlab:

1. GitHub.com par free account banao → **New repository** (naam: `jarvis-assistant`)
2. Is folder ki saari files us repo me upload karo (web upload ya `git push`)
3. Repo me **Actions** tab kholo → "Build Jarvis APK" chalega → 3-5 min me
   **jarvis-assistant-apk** artifact download karne ko milega → wahi APK hai 🎉
4. Wo APK phone me install kar lo.

Har baar code change karke push karoge to naya APK auto ban jayega.

## ⚠️ Sachai wali baat (Android security limits)

Android kisi bhi app ko phone ka "100% pura control" nahi deta — ye Google ki
security hai, todna possible/safe nahi. Ye Jarvis standard permissions +
Accessibility se wo sab karta hai jo legally possible hai: apps kholna, call/SMS/
WhatsApp, alarm/timer, WiFi/Bluetooth panel, web search, screen padhna, home/back/
recents, tap/swipe. Root ya device-owner trick is APK me NAHI hai (phone kharab /
banking apps block ho sakte hain usse), isliye safe wala rasta hi rakha gaya hai.

## 🔐 Privacy

- Dono keys sirf tumhare phone me save hoti hain, APK/code me nahi.
- Wake-word ("Hey Jarvis") phone ke andar hi sunta hai (internet nahi jata).
- Sirf tumhara bola hua command Gemini ko jata hai jawab/action ke liye.

## 📁 Project structure

```
app/src/main/java/com/jarvis/assistant/
├── MainActivity.kt                  ← main screen (START / Talk / Accessibility / Keys)
├── KeysActivity.kt                  ← API keys daalne ki screen
├── service/VoiceAssistantService.kt ← "Hey Jarvis" sunna → command → Gemini → jawab
├── service/JarvisAccessibilityService.kt ← screen control (tap/swipe/read/home/back)
├── data/GeminiClient.kt             ← Google Gemini API (gemini-2.0-flash, fast)
├── domain/CommandExecutor.kt        ← asli kaam: call, SMS, WhatsApp, alarm, app open...
├── domain/IntentSchemas.kt          ← Gemini ko diye gaye tools/actions
├── receiver/BootReceiver.kt         ← phone restart ke baad auto-start
└── util/ (KeysStore, TtsSpeaker, StatusBus)
```
