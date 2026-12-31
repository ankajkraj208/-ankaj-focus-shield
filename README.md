# Ankaj — Focus & Distraction Blocker

**Ankaj** is a minimalist, deep OLED black Android digital wellbeing and focus app built with Kotlin, Jetpack Compose, Material 3, and Firebase.

## Features

- **Focus Timer & Modes**: Pomodoro, Focus, Strict Mode, and Stopwatch timers with ambient soundscapes (Rain & Brown Noise).
- **Strict Mode Focus Guard (Play-Protect & UPI Safe)**: Select any installed app (YouTube, Instagram, Facebook, Chrome, etc.) or tap **Block All** for common distractions. Uses Android's standard **Usage Access** (no Accessibility Service!) so Google Pay, UPI apps, and direct APK installs work smoothly with zero Play Protect blocks.
- **Non-Cancellable Timed Lock & Emergency Pause**: Timed Strict Mode locks cannot be cancelled early. In a genuine emergency, a single **2-minute emergency pause** is allowed per session and automatically re-locks after 2:00.
- **Real-Time Screen Time Insights**: View daily screen time, top apps, and hourly usage patterns via Android Usage Access.
- **Multiplayer Study Rooms**: Create or join public/private study rooms with a 6-character code, live status, and focus leaderboards.
- **AI Focus Coach**: Personalized study strategies and distraction recovery tips powered by Gemini (Firebase AI Logic).
- **13 Languages**: English, हिन्दी, Hinglish, বাংলা, తెలుగు, मराठी, தமிழ், اردو, ગુજરાતી, ಕನ್ನಡ, മലയാളം, ਪੰਜਾਬੀ, and ଓଡ଼ିଆ.

## Direct Download (Free — No Unzipping Needed)

Download the latest **Ankaj.apk** directly from the **Releases** section on the right side of this GitHub repository, tap it to install on Android (allow *Install unknown apps* if prompted), and start focusing!

## How to Build & Publish the APK (Free on GitHub)

1. *(Optional, for Google Sign-In & Cloud Sync)* Add your `app/google-services.json` file to **Settings → Secrets and variables → Actions** as a repository secret named `GOOGLE_SERVICES_JSON`.
2. Open the **Actions** tab on GitHub and select **Build Ankaj APK**.
3. Click **Run workflow** (or push to `main`).
4. Once the build finishes with a green checkmark, **Ankaj.apk** is automatically published to **Releases → Latest** with a direct shareable download link!

## Device Setup After Installing

- Open the **Shield** or **Insights** tab → **Grant Access** → allow **Usage Access** for Ankaj so Focus Guard and screen time tracking work.
- Allow **Notifications** when prompted so your Goal reminders pop up right away if you open a blocked app during Strict Mode.
