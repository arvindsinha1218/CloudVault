# CloudVault: Web MVP

Secure cloud storage for individuals, families and businesses in India. This repository is the **Release 1 web** build from the *CloudVault Product Blueprint*. Mobile and desktop apps are out of scope.

| Layer | Stack |
|---|---|
| Web | React 18, TypeScript, Vite, Tailwind CSS v4, TanStack Query, Zustand, React Router |
| API and worker | Spring Boot 3.3, Java 21, Spring Security (JWT), JPA and Flyway |
| Database | PostgreSQL 16 |
| Object storage | Oracle Cloud Object Storage through pre-authenticated requests (PARs). Dev mode uses signed local URLs. |
| Payments | Razorpay (Orders and webhooks). Dev mode uses a mock gateway with signed webhooks. |
| Deployment | Docker images for the API, worker and web (nginx) |

## Run it locally

Prerequisites: Docker Desktop and Node 20+.

1. Create a `.env` file in the project root (it is git-ignored) with local development values:

```
DB_USERNAME=cloudvault
DB_PASSWORD=<choose-a-local-password>
ADMIN_EMAIL=admin@cloudvault.local
ADMIN_PASSWORD=<choose-an-admin-password>
```

2. Start PostgreSQL and the API. The first run builds the image, which takes a few minutes.

```powershell
docker compose up -d --build
```

3. Start the web app.

```powershell
npm --prefix web install
```

```powershell
npm --prefix web run dev
```

Open http://localhost:5173 and create an account.

**Dev conveniences**

- **Admin account.** A platform admin is created from `ADMIN_EMAIL` and `ADMIN_PASSWORD` in `.env`. Sign in with it to open **Admin**.
- **Dev outbox.** http://localhost:5173/dev/outbox shows the emails the API would send: password resets, invitations and receipts.
- **Test payments.** Upgrading on **Billing** opens a test checkout. Use **Pay (test)** to send a signed success webhook, or simulate a failed payment.
- **Malware scan test.** Upload a file that contains the EICAR test string. The worker quarantines it, and it can't be downloaded.

## How the blueprint maps to the code

| Blueprint area | Where it lives |
|---|---|
| Personal and business accounts, multi-tenant | `tenant/`, `auth/`. The tenant comes from the JWT and is re-checked against membership on every request (`security/JwtAuthFilter`). |
| Folders, upload and download, recent, starred, trash, search, versions | `drive/` and `web/src/pages/*`, `web/src/components/file-manager/*` |
| Quota (Available = quota − used − reserved) | `storage/QuotaService`: `SELECT … FOR UPDATE` reservation at initiate, commit at completion, release on abort or expiry. Every change is written to `storage_ledger`. |
| Upload flow | `POST /uploads/initiate` (Idempotency-Key, quota reservation, presigned PUT) → direct PUT to storage → `POST /uploads/{id}/complete` (size and SHA-256 verification, MIME sniffing, ledger commit, scan queued) |
| Secure downloads | Short-lived URLs are issued only after a permission check, a clean scan and a check of the monthly download allowance. Every download is audited. |
| Sharing | `sharing/`: expiring links, optional password, download limits, revocation, and sharing with people (view or edit). Link tokens are stored only as hashes. |
| Plans, billing, grace period | `billing/`: 8 seeded plans, checkout, idempotent webhooks (`payment_webhook_events`), ACTIVE → GRACE_PERIOD → RESTRICTED, cancel and resume, invoices. Downgrades never delete files. |
| Team, roles, audit | Owner, Admin, Member and Viewer roles; invitations; `audit_logs` (`GET /audit`, on paid plans) |
| Account security | BCrypt passwords, TOTP two-step verification, rotating refresh tokens in HttpOnly cookies, device sessions with revocation, rate limits |
| Admin console | `admin/` and `web/src/pages/Admin.tsx`: customers (suspend or reactivate), plans, payments, support, alerts, analytics, usage reconciliation |
| Background worker | `worker/WorkerJobs`: malware scan queue (`SKIP LOCKED`), expired uploads, trash and version retention per plan, subscription lifecycle, nightly reconciliation |

## Production deployment

**Free hosting (Vercel + Render + Neon):** follow [DEPLOY.md](DEPLOY.md).

**Self-hosted with Docker Compose:**

Create a `.env.prod` file (git-ignored) with these settings. Generate secrets with `openssl rand -base64 48`.

| Variable | Purpose |
|---|---|
| `PUBLIC_URL` | Public HTTPS address of the site, e.g. `https://cloudvault.example.com` |
| `WEB_PORT` | Host port for the web container (default 8080) |
| `DB_USERNAME`, `DB_PASSWORD` | PostgreSQL credentials |
| `JWT_SECRET` | Token signing key, at least 32 random bytes |
| `STORAGE_PROVIDER` | `oci` (or `local` for a single server) |
| `OCI_AUTH`, `OCI_REGION`, `OCI_NAMESPACE`, `OCI_BUCKET` | Oracle Cloud Object Storage; `instance_principal` auth is recommended |
| `BILLING_GATEWAY` | `razorpay` |
| `RAZORPAY_KEY_ID`, `RAZORPAY_KEY_SECRET`, `RAZORPAY_WEBHOOK_SECRET` | Razorpay API and webhook keys |
| `ADMIN_EMAIL`, `ADMIN_PASSWORD` | Optional: creates the first platform admin on startup |

Then run:

```powershell
docker compose -f docker-compose.prod.yml --env-file .env.prod up -d --build
```

This starts four containers:

- `web`: nginx serving the app and proxying `/api`.
- `api`: the API, with the worker turned off.
- `worker`: the same image, run with the `worker` profile.
- `postgres`: the database, on an internal-only network.

Put a TLS load balancer in front of `web`.

### Before going live

- **OCI bucket.** Make the bucket private, and add a CORS rule that allows `PUT` and `GET` from `PUBLIC_URL`, because browsers upload straight to PAR URLs. Give the instance principal `manage objects` and `manage preauthenticated-requests` on the bucket.
- **Razorpay.** Register the webhook `{PUBLIC_URL}/api/v1/payments/webhooks/razorpay` for `payment.captured`, `order.paid` and `payment.failed`.
- **Secrets.** Use long random values for `JWT_SECRET` and `DB_PASSWORD`. Never reuse the dev `.env` values.
- **Legal pages.** `/terms` and `/privacy` are template text and need legal review.

## Implemented but not verified here

- **OCI Object Storage provider** (`storage/OciStorageProvider`): written against the OCI SDK. It was not run against a real bucket, because no tenancy credentials were available.
- **Razorpay gateway**: implements Orders, Checkout and webhook HMAC verification. Renewals are new orders, not Razorpay Subscriptions. Untested without test keys.

## Known MVP limits

- Uploads use single-PUT mode only; there are no resumable multipart uploads yet. Large files are limited by browser and network reliability.
- The malware scanner is built in: an EICAR signature check plus detection of executables disguised with another extension. Swap in ClamAV or OCI scanning for production.
- Folder sharing with people isn't available; files can be shared individually.
- Email delivery is logged to `notification_logs` and shown in the dev outbox. Connect an email provider (SES, OCI Email Delivery) in `NotificationService`.
- Rate limiting is per instance, in memory. Move it to Redis when running more than one API instance.
