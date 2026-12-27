# Ankaj — Focus & Distraction Blocker

**Ankaj** is a minimalist, deep OLED black Android digital wellbeing and focus app built with Kotlin, Jetpack Compose, Material 3, and Firebase.

## Features

- **Focus Timer & Modes**: Pomodoro, Focus, Strict Mode, and Stopwatch timers with ambient soundscapes (Rain & Brown Noise).
- **Strict Mode App Blocker**: Select any installed app (YouTube, Instagram, Facebook, Chrome, etc.) or tap **Block All** for common distractions. Opening a blocked app during Strict Mode immediately auto-exits and displays your **Goal pop-up**.
- **Non-Cancellable Timed Lock & Emergency Pause**: Timed Strict Mode locks cannot be cancelled early. In a genuine emergency, a single **2-minute emergency pause** is allowed per session and automatically re-locks after 2:00.
- **Reels & Shorts Blocker**: Block short-form feeds (YouTube Shorts, Instagram Reels, Facebook Reels, Snapchat Spotlight) using Android's optional Accessibility Service.
- **Real-Time Screen Time Insights**: View daily screen time, top apps, and hourly usage patterns via Android Usage Access.
- **Multiplayer Study Rooms**: Create or join public/private study rooms with a 6-character code, live status, and focus leaderboards.
- **AI Focus Coach**: Personalized study strategies and distraction recovery tips powered by Gemini (Firebase AI Logic).
- **13 Languages**: English, हिन्दी, Hinglish, বাংলা, తెలుగు, मराठी, தமிழ், اردو, ગુજરાતી, ಕನ್ನಡ, മലയാളം, ਪੰਜਾਬੀ, and ଓଡ଼ିଆ.

## How to Build & Download the APK (Free on GitHub)

1. *(Required for Google Sign-In & Cloud Sync)* Add your `app/google-services.json` file to **Settings → Secrets and variables → Actions** as a repository secret named `GOOGLE_SERVICES_JSON` (or place it directly in `app/` in a private repository).
2. Open the **Actions** tab on GitHub and select **Build Ankaj APK**.
3. Click **Run workflow** (or push to `main`).
4. Once the build finishes with a green checkmark, download **Artifacts → Ankaj-Debug-APK**, unzip it, and install `app-debug.apk` on your Android phone.

## Device Setup After Installing

- Open the **Shield** tab → **Enable Shield Service** → **Downloaded Apps → Ankaj → Turn ON** to enable auto-exit blocking and Reels/Shorts detection.
- Open the **Insights** tab → **Grant Access** to enable screen time tracking.
