# Privacy Policy

**Last updated: December 31, 2026**

## 1. Scope And Controller

This policy explains how the ARVIO project processes personal data in the Android app, ARVIO Cloud account portal, and ARVIO Web. ARVIO is an open-source media hub and does not host, sell, or distribute movies, series, live TV channels, playlists, or third-party streams.

The ARVIO project owner is the data controller for ARVIO Cloud, the account portal, first-party usage measurements, and first-party website services. Third-party services that you connect may act as separate controllers under their own privacy policies.

For privacy requests, use the secure account deletion page at [auth.arvio.tv/delete](https://auth.arvio.tv/delete) or contact the project through [GitHub](https://github.com/ProdigyV21/ARVIO). Do not put passwords, tokens, identity documents, or other sensitive data in a public GitHub issue.

## 2. Data Stored Only On Your Device

ARVIO can store profiles, preferences, playback progress, watch history, watchlist entries, addon configuration, IPTV configuration, home-server configuration, caches, and authorization tokens locally on your device. This local data is not received by ARVIO unless you enable a cloud feature, send a diagnostic report, or connect a third-party service that needs it.

You can remove local data by using the relevant in-app controls, clearing Android app data, or uninstalling the app.

## 3. ARVIO Cloud Account And Sync

Creating an ARVIO Cloud account processes:

- Your email address, account identifier, password hash, authentication sessions, and password-reset records
- Profiles (including their names and a profile photo you add), settings, catalog order, addon configuration, IPTV configuration, watchlist, watch history, playback progress, and other data you choose to sync
- Security and operational information such as timestamps, request metadata, and IP address in infrastructure logs

ARVIO stores a one-way password hash, not your plain-text password. ARVIO Cloud is optional; the Android app can be used without an ARVIO Cloud account.

The legal basis for account authentication and requested cloud sync is performance of the service you request (GDPR Article 6(1)(b)). Security, abuse prevention, reliability, and limited operational logging are based on ARVIO's legitimate interests in operating and protecting the service (Article 6(1)(f)).

### AI subtitles included with ARVIO Premium

When you choose **Included with ARVIO Premium** as the AI model in Settings, the app sends the subtitle lines to translate, or for Live TV a few seconds of the channel's audio at a time together with the last few subtitle lines, to ARVIO's server on Cloudflare. That server passes them to the Google Gemini API and returns the translation. ARVIO does not store or log the lines, the audio or the translations, and does not send Google your account, email address or the title you are watching. A signed pass shows that the account has Premium; it contains a pseudonymous account value, not your email address. ARVIO stores only how many lines that pseudonymous account used in the current month, to apply the monthly allowance.

Nothing is sent this way unless you make this choice. It is part of the Premium service you request (GDPR Article 6(1)(b)). If you use your own AI key instead, the app contacts the AI provider you chose directly and ARVIO's server is not involved.

### The remote

On your home network, your phone and the TV talk to each other directly. Nothing goes to ARVIO, and only devices you paired with the TV can control it. You switch this on under **Phone remote** in the TV's Settings.

If you also switch on **Control from ARVIO Web, anywhere** on a TV, that TV stays connected to ARVIO's server on Cloudflare. The server passes on what you press and type, the name of the TV, and, while a remote is open, what the TV is playing: the title, artwork address, position, and the names of the audio and subtitle tracks. When you browse on the remote, it also passes on what you search for and what the TV answers: titles from Home, Continue Watching and the watchlist of the open profile, episodes and what is watched, and the names of channels, their groups and programmes. ARVIO does not store or log any of this. The addresses of your sources, and which sources a title has, are never sent. Signed passes identify the account by a pseudonymous value, not your email address.

Whoever has a guest link sees and controls the same as you until the link ends. ARVIO stores the name you gave the guest, when the link ends, a hash of its secret, and the identifier and email address of your account, to check your membership when the guest uses it. It is removed when you end the link, or at the latest by the daily cleanup after it has ended. This is part of the service you request (GDPR Article 6(1)(b)).

### The assistant

When you ask the assistant something, your question and your last few questions go to ARVIO's server on Cloudflare, together with what it needs to answer: the names of your Home rows and the kind of list behind them, the names and values of your settings, the names of your playlists and TV categories, and, for a question about Live TV, names of channels or titles, times and short descriptions of programmes from your TV guide. ARVIO never sends playlist addresses, logins, API keys or provider identifiers, and leaves out categories you locked with a PIN.

The titles you watched and saved are sent only if you switch on **Use my watch history and watchlist** in the assistant. That switch is off by default and applies to one profile on one device; the titles are then sent with each question until you switch it off. This is based on your consent (GDPR Article 6(1)(a)).

With ARVIO Premium, the server passes the question and this data to the Anthropic Claude API without your account or email address. With your own AI key, your app sends them directly to the AI provider you chose; ARVIO's server only prepares the question and checks the answer. ARVIO does not store or log questions, data or answers. It stores only how many requests a pseudonymous account made in the current month and the total monthly cost.

## 4. Diagnostics And Usage Measurement

Release builds have two independent, device-local choices in Settings: **Share crash diagnostics** and **Share usage statistics**. Neither choice is cloud-synced. Usage statistics are off by default. Existing crash-reporting preferences are preserved.

### Crash diagnostics

ARVIO can send Java/Kotlin and native crash stack traces, exception details, app version and build, device model, Android version, and limited diagnostic breadcrumbs to Firebase Crashlytics. Each report carries random installation identifiers that Firebase creates for this copy of the app (a Crashlytics installation UUID and a Firebase installation ID), so that crashes can be counted per installation. They are not the advertising ID or a hardware identifier, and reinstalling the app or clearing its data replaces them. Older Android devices can send a bounded non-fatal report when the foreground UI freezes. No screenshots or session recordings are collected. App-provided diagnostic logs are sanitized to remove URLs, email addresses, tokens, and IP addresses. Exception text and infrastructure transport can still contain personal data such as an IP address, so ARVIO does not describe crash reports as anonymous. New builds no longer contain the Sentry SDK; older installed builds can continue reporting to Sentry until updated.

### Optional usage statistics

When you enable **Share usage statistics**, Firebase Analytics measures sessions, fixed screen names, playback startup time, playback error codes, and a bounded buffering sample. It uses an app-instance identifier and device/app information. Google also derives an approximate location (such as country or city) from the IP address of the connection; ARVIO does not ask for location access and never receives your exact location. ARVIO does not send watched titles, searches, provider URLs, account identifiers or email addresses to Firebase Analytics. Advertising identifiers, ad storage, advertising personalization and automatic screen reporting are disabled. Disabling usage statistics stops collection and resets the local Analytics state. These optional statistics use your consent; declining them does not affect playback or cloud sync.

### App-open measurement

At most once per 24 hours, ARVIO can send an `app_open` event containing a random install identifier, app version, Android API level, device type, distribution type, and account/profile identifiers when signed in. The backend converts direct identifiers into keyed pseudonymous values before storing the event. This measurement is used only to estimate daily and weekly active use and release adoption; it is not used for advertising or user profiling.

Crash diagnostics are based on ARVIO's legitimate interests in finding crashes and maintaining a reliable service (Article 6(1)(f)); you can object by turning **Share crash diagnostics** off. The app-open measurement above runs only with the separate usage-statistics opt-in. Turning either choice off does not affect playback, accounts, or cloud sync.

### Website analytics and the ARVIO Premium funnel

The public website uses Netlify's server-side traffic analytics to count page requests, approximate unique visitors, referrers, and countries from delivery logs. ARVIO does not add advertising trackers or cross-site profiling cookies.

Premium pages also measure page views and clicks to ARVIO Web or Ko-fi using a random, short-lived navigation ID and coarse campaign tags. The website keeps this ID in memory and passes it only between ARVIO pages; it is not sent to Ko-fi. ARVIO Web can retain this attribution in session storage for up to 24 hours to connect a visit with the subsequent sign-in. Browser Do Not Track and Global Privacy Control signals disable this browser measurement. The endpoint uses short-lived keyed network hashes to limit abuse; it does not store raw IP addresses in these measurement records.

After you sign in to ARVIO Web, ARVIO records a small set of Premium service events such as viewing the membership screen, opening checkout, linking a membership, and completing the first successful playback. Historical records may include trials offered before October 23, 2026; new hosted Web trials are no longer available. Account identifiers are converted into a keyed pseudonymous value before storage. Events can contain coarse campaign attribution and device or outcome labels, but not your email address, watched title, stream URL, addon URL, or payment details. Ko-fi separately handles payment details under its own privacy policy.

These measurements are used to understand whether account connection, trials, playback, and membership activation work correctly and where the service needs improvement. They are not used for advertising or sold to third parties. They are based on ARVIO's legitimate interests in operating and improving the optional Premium service (Article 6(1)(f)).

### Retired trial emails

Hosted ARVIO Web no longer offers trials or sends trial confirmation, reminder or expiry messages. Pending legacy trial jobs are suppressed in bounded background batches and their encrypted delivery addresses are removed. Minimal audit records remain until normal retention cleanup. This retired queue is not a general marketing mailing list. Account verification and password-reset emails are unchanged.

## 5. Optional Third-Party Services

Data is also sent to services you deliberately use or connect:

| Service | Purpose | Privacy policy |
| --- | --- | --- |
| Netlify infrastructure | ARVIO websites, account functions, cloud sync, and storage | [netlify.com/privacy](https://www.netlify.com/privacy/) |
| Resend | Account verification and password-reset email delivery | [resend.com/legal/privacy-policy](https://resend.com/legal/privacy-policy) |
| Firebase Crashlytics and Google Analytics for Firebase | Optional crash diagnostics and separately opted-in usage statistics | [firebase.google.com/support/privacy](https://firebase.google.com/support/privacy) |
| TMDB | Movie and TV metadata and images | [themoviedb.org/privacy-policy](https://www.themoviedb.org/privacy-policy) |
| Trakt.tv | Optional watch history, progress, ratings, and watchlist sync | [trakt.tv/privacy](https://trakt.tv/privacy) |
| Discord | Optional Rich Presence login and the title/playback status you choose to display | [discord.com/privacy](https://discord.com/privacy) |
| Cloudflare | ARVIO's server for ARVIO Web streams, public reviews, the remote from anywhere, Premium AI subtitles and the assistant | [cloudflare.com/privacypolicy](https://www.cloudflare.com/privacypolicy/) |
| Anthropic Claude API | The optional assistant, through ARVIO Premium, and translating public reviews of a title (the review texts only, nothing about you) | [anthropic.com/legal/privacy](https://www.anthropic.com/legal/privacy) |
| Google Gemini API | Optional AI subtitle translation, through ARVIO Premium or with your own key, and the assistant with your own key | [policies.google.com/privacy](https://policies.google.com/privacy) |
| Groq | Optional AI subtitle translation and the assistant, with your own key | [groq.com/privacy-policy](https://groq.com/privacy-policy) |
| Ko-fi | Optional ARVIO Web membership verification | [ko-fi.com/privacy](https://ko-fi.com/privacy) |
| User-configured services | Addons, IPTV providers, Plex, Jellyfin, Emby, debrid services, and URLs you add | Governed by the provider you configure |

ARVIO sends only the data needed for the requested integration. Third-party services may process data outside the European Economic Area under their own transfer mechanisms and terms.

### Device identifier for media servers

When you connect Plex, Jellyfin, Emby or another home server, the app sends that server, and for Plex also plex.tv, the Android ID of your device: an identifier that Android creates, separate for each app since Android 8 and shared by the apps on the device on older versions. These services use it to recognize the device and list it under your account. When you connect a Jellyfin or Emby server for music, a random identifier made by the app is used instead. ARVIO's own servers do not receive the Android ID, and it is not used for advertising or tracking. Nothing is sent this way if you do not connect a home server.

If you add a Stalker portal, the MAC address you type in for that portal is sent to that portal. It is the address you enter, not one read from your device.

## 6. Retention

- Local data remains until you remove it, clear app data, or uninstall ARVIO.
- ARVIO Cloud account and sync data remains while the account is active and is deleted when account deletion completes, except for a minimal record required to prove or secure the deletion.
- Stored first-party app-open events are retained for up to 31 days.
- Pseudonymous Premium funnel events are retained for up to 90 days.
- Public Premium navigation events are removed after a 30-day calendar window, and measurement rate-limit records after two days. Cleanup runs periodically.
- Retired Premium trial email jobs are suppressed without sending; encrypted delivery addresses are removed during suppression. Completed or suppressed audit records are removed after 14 days by periodic cleanup.
- The Premium AI subtitle line count is removed about 40 days after its last use.
- Password-reset and device-pairing codes expire after a short operational period.
- Crash diagnostics follow Firebase retention; historical Sentry reports remain subject to its retention. Analytics follows the configured Google Analytics retention. Data is kept only as long as needed to investigate stability and service usage.
- Infrastructure security logs follow the hosting provider's operational retention schedule.

ARVIO may keep data longer where required by law, to resolve a dispute, or to prevent abuse, and will keep only what is necessary for that purpose.

## 7. Security

ARVIO uses HTTPS for first-party cloud services and supported APIs, hashes account passwords with a salted memory-hard password function, limits crash-report contents, and scopes cloud data to authenticated accounts. No system is risk-free.

ARVIO also permits user-configured HTTP URLs for local servers and IPTV providers because some private-network services do not support HTTPS. HTTP traffic is not encrypted. Prefer HTTPS and only add services you trust.

## 8. Your Rights

Depending on where you live, you may have the right to access, correct, export, restrict, object to, or delete your personal data, and to complain to your local data-protection authority. You can:

- Disable diagnostics and usage reporting in app Settings
- Disconnect Trakt, Discord, and other optional services in app Settings
- Revoke ARVIO from the relevant third-party account
- Delete your ARVIO Cloud account and synced data at [auth.arvio.tv/delete](https://auth.arvio.tv/delete)

ARVIO may need to verify that a request concerns your account before acting on it.

## 9. Children's Privacy

ARVIO is not directed at children who cannot legally manage their own online account in their country. ARVIO does not knowingly create cloud accounts for such children without authorization from a parent or guardian.

## 10. Changes

This policy may change when ARVIO's services or legal obligations change. Material changes will be published with a new date, and an in-app or account notice will be used when appropriate.

---

*ARVIO is an open-source project licensed under Apache 2.0.*
