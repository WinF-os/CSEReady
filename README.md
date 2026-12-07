# CSE Ready

Civil Service Exam reviewer (Philippines) - Professional and Subprofessional. Vanilla-JS PWA, no build step.

- Built-in question bank (`bank.js`): hand-written Verbal, Analytical and General Information items plus generators for Numerical, series, vocabulary and Clerical items.
- Practice by subtest, timed mock exams (quick / half / full), mistake review, progress tracking.
- Optional AI generate: user pastes their own Gemini key (Profile); calls go straight from the browser to Google. No backend.
- All data stays in the browser (localStorage key `cseready-v1`).

Bump `CSE_VERSION` in `app.js` and `CACHE_NAME` in `sw.js` together on every change.
Independent study aid, not affiliated with the Civil Service Commission.

## Android app
- `android/` is a plain-Java WebView shell; `build-apk.ps1` copies the web files into it and builds `<Name>V1_00_02.apk`.
- Tap the version tag in the header to update: the app reads the latest GitHub Release of this repo, downloads the `.apk` asset and opens the Android installer (first time it asks to allow "Install unknown apps").
- Release steps: bump `versionName`/`versionCode` in `android/app/build.gradle` (versionCode = major*10000 + minor*100 + patch) together with the version in `app.js` and `sw.js`, run `build-apk.ps1`, then publish a release tagged `v1.00.NN` with the APK attached.
