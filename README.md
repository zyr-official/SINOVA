# SINOVA

Custom Android movie & series app with a VPS-hosted catalogue API and a private web admin.

## Repository status

- Android client: Kotlin + Jetpack Compose starter UI.
- Backend: FastAPI + SQLite API in `server/`.
- Admin: private web dashboard at `/admin`.
- Deployment: Docker Compose + Caddy (automatic HTTPS).
- Planned API/admin address: `https://api.pingooshop.ir`.
- Video playback: Android Media3/ExoPlayer is the intended playback engine. HLS support is documented by Android: https://developer.android.com/media/media3/exoplayer/hls

The catalogue is initially empty. Only publish media for which you have the required distribution and streaming rights. TMDB-style metadata or posters do not grant video streaming rights.

## VPS deployment

Requirements: Ubuntu 22.04/24.04, Docker Engine + Compose plugin, a domain/subdomain whose DNS A record points to the VPS IPv4 address, and ports 80/443 open.

1. In Cloudflare DNS, create an `A` record: `api` → your SINOVA VPS IPv4 address. For the initial certificate setup, set it to DNS only (not proxied) until Caddy has obtained the HTTPS certificate.
2. Clone the repository on the VPS:
   ```bash
   git clone https://github.com/zyr-official/SINOVA.git
   cd SINOVA
   ```
3. Create secrets and environment configuration:
   ```bash
   cp .env.example .env
   openssl rand -hex 32
   ```
   Put the generated value in `SINOVA_TOKEN_SECRET`. Set a unique admin password of at least 14 characters in `SINOVA_ADMIN_PASSWORD`. Keep `SINOVA_DOMAIN=api.pingooshop.ir` and set `ACME_EMAIL` to your email. Never commit `.env`.
4. Start the services:
   ```bash
   docker compose up -d --build
   docker compose logs -f
   ```
5. Check health: `https://api.pingooshop.ir/health`
6. Open the private admin dashboard: `https://api.pingooshop.ir/admin`

The API container stores SQLite at `/data/sinova.db` in a persistent Docker volume. Back up this volume regularly. Do not store large movie files on a small VPS; use licensed object storage/CDN delivery for video and use the VPS for metadata and administration.

## API

- `GET /health`
- `GET /api/titles?q=&genre=&kind=`
- `GET /api/titles/{id}`
- `POST /api/admin/login` — returns a 12-hour bearer token.
- `GET /api/admin/titles`
- `POST /api/admin/titles`
- `PUT /api/admin/titles/{id}`
- `DELETE /api/admin/titles/{id}`
- `POST /api/admin/titles/{id}/episodes`

Admin endpoints require `Authorization: Bearer <token>`. Use HTTPS in production. Change all example secrets before deployment.

## Important next steps

1. Deploy this backend to the VPS and point DNS to it.
2. Connect the Android app to the API base URL.
3. Add a licensed HLS stream and validate playback, audio tracks and subtitles.
4. Add account management, signed playback URLs, rate limiting, backups and monitoring before public launch.

## Android build

Open this repository in Android Studio and run the `app` configuration, or use the GitHub Actions workflow to build a debug APK. The APK is not considered release-ready until the workflow passes and it is tested on real devices.


## Video storage with Cloudflare R2

The admin panel can upload MP4/WebM/MOV files directly from the browser to Cloudflare R2 using short-lived presigned PUT URLs. Video bytes do not pass through the VPS. Configure these variables in the VPS `.env` file:

- `R2_ACCOUNT_ID`
- `R2_ACCESS_KEY_ID`
- `R2_SECRET_ACCESS_KEY`
- `R2_BUCKET`
- `R2_PUBLIC_BASE_URL` (the public custom-domain base URL for the bucket, without a trailing slash)

Create an R2 bucket, create an S3 API token scoped to that bucket with Object Read & Write, and connect a public custom domain to the bucket (for example, `media.example.com`). Configure the bucket CORS policy to allow browser PUT uploads from `https://api.pingooshop.ir`, allow the `PUT` method and the `Content-Type` header, and expose the `ETag` response header. Do not put R2 secrets in the Android app or GitHub.

After setting the environment variables, rebuild the API container. The panel currently uploads individual files up to 5 GB; it does not transcode files into HLS. MP4 is suitable for initial testing; for adaptive HLS, prepare licensed HLS renditions with a video processing service and store the resulting playlist/segments in a streaming-compatible origin. Only upload content for which you hold distribution and streaming rights.
