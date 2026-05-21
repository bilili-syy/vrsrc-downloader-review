# vrSrc Review Notes

## Network endpoints

The public source references only:

- `https://vrsrc.fyi/api/games`
- The download base URL supplied by vrSrc at build time.

No fallback mirrors or third-party file hosts are compiled into this review
build.

## API key implementation

Credentials are injected through Gradle build config fields:

- `VRSRC_API_KEY`
- `VRSRC_API_HEADER`
- `VRSRC_DOWNLOAD_BASE_URL`
- `VRSRC_ARCHIVE_PASSWORD`

The same configured header is attached to catalog API requests and rclone HTTP
download requests.

## Bandwidth policy

Downloads are queued one at a time. rclone is configured with one transfer and
two streams per transfer to avoid aggressive parallel fetching.

## Unsupported behavior

The application does not implement bulk download, download-all, advertising,
donations, payment flows, or third-party promotional links.
