# vrSrc Downloader

An open-source Android client prepared for vrSrc application review.

This repository does not include an API key, private server URL, signed APK,
advertising, sponsorship links, or monetization code. Protected downloads are
disabled until vrSrc issues application-specific credentials.

## Compliance notes

- Open source Android project with Gradle wrapper included.
- No bulk retrieval feature.
- No self-promotion, ads, payment links, or monetization hooks.
- Public source contains only vrSrc network endpoints and local app files.
- API key is injected from local build configuration or environment variables.
- Download requests use conservative bandwidth settings:
  - `--transfers 1`
  - `--multi-thread-streams 2`
  - `--buffer-size 8M`
- The app reads vrSrc release metadata including `isoutdated` so users can see
  when catalog entries are marked outdated.

## Build requirements

- Android SDK with API 34 installed.
- JDK compatible with Android Gradle Plugin 8.x.

## Local configuration

Copy the example file and fill in local values:

```powershell
Copy-Item local.properties.example local.properties
```

Minimum local build configuration:

```properties
sdk.dir=C\:\\Users\\your-name\\AppData\\Local\\Android\\Sdk
```

After vrSrc approval, add the values supplied in the implementation
instructions:

```properties
vrsrc.apiKey=YOUR_APPLICATION_KEY
vrsrc.apiHeader=Authorization
vrsrc.downloadBaseUrl=https://download.vrsrc.fyi/
vrsrc.archivePassword=OPTIONAL_ARCHIVE_PASSWORD_IF_REQUIRED
```

Alternatively, use environment variables:

```text
VRSRC_API_KEY
VRSRC_API_HEADER
VRSRC_DOWNLOAD_BASE_URL
VRSRC_ARCHIVE_PASSWORD
```

## Build

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug
```

On macOS or Linux:

```bash
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

## Runtime behavior without credentials

The game catalog can load from the public vrSrc API when available. Protected
downloads fail closed with a clear message until all required vrSrc credentials
are configured.

## Key handling

The API key is not stored in source code. It is read at build time from
`local.properties` or environment variables and placed into `BuildConfig` for
the generated APK. Do not publish built APKs containing a private key.

## Project status

This repository is intended for review and source submission. If vrSrc provides
additional upload configuration or contribution endpoints, implement them in
source before building a production APK with the issued key.
