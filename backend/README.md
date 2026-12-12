# Meiduo Cake Shop Backend

Spring Boot 3 API for the existing Vue frontend. The API uses MySQL 8 and applies schema changes with Flyway when the application starts.

## Local setup

1. Create an empty database with UTF-8 support:

   ```sql
   CREATE DATABASE meiduo_cake_shop CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
   ```

2. Generate a Base64-encoded 32-byte pickup-code key once and store it securely. Keep and reuse the same value on every restart. In PowerShell, run:

   ```powershell
   [byte[]]$pickupBytes = New-Object byte[] 32
   $pickupRng = [Security.Cryptography.RandomNumberGenerator]::Create()
   $pickupRng.GetBytes($pickupBytes)
   $pickupRng.Dispose()
   [Convert]::ToBase64String($pickupBytes)
   ```

3. Configure the connection and first administrator in the shell before starting the app, or place the same `KEY=value` entries in the ignored `backend/.env` file. Do not commit real credentials.

   ```powershell
   $env:DB_URL = 'jdbc:mysql://localhost:3306/meiduo_cake_shop?useUnicode=true&characterEncoding=utf8&serverTimezone=Asia/Shanghai'
   $env:DB_USERNAME = 'root'
   $env:DB_PASSWORD = 'your-local-password'
   $env:INITIAL_ADMIN_PHONE = '13800000001'
   $env:INITIAL_ADMIN_PASSWORD = 'choose-a-password-at-least-12-characters'
   $env:PICKUP_CODE_KEY = 'the-same-saved-base64-key-each-time'
   ```

4. Start the API from this directory:

   ```powershell
   D:\my.app\apache-maven-3.9.9\bin\mvn.cmd spring-boot:run
   ```

   Or use `mvn spring-boot:run` when Maven is on `PATH`.

On first startup Flyway applies the numbered SQL migrations. They create the core business tables, add staff handover records, seed the 18 cakes and their current frontend image paths and 6/8-inch prices, then add three sample pickup slots for the current date. The admin account is created only when both `INITIAL_ADMIN_PHONE` and `INITIAL_ADMIN_PASSWORD` are set, and only if that phone is not already registered.

## Current endpoints

- `GET /api/health` — application status
- `POST /api/auth/register` — create a customer account
- `POST /api/auth/login` — start a server-side session
- `POST /api/auth/logout` — end the current session
- `GET /api/me` — read the signed-in account
- `PATCH /api/me` — update the profile and pickup contact
- `POST /api/auth/password` — change the password and invalidate old sessions
- `GET /api/categories`, `GET /api/cakes`, `GET /api/cakes/{id}` — public catalog
- `/api/admin/categories` — administrator category management
- `/api/admin/cakes` — administrator cake management, status and size/option prices
- `POST /api/admin/cakes/{id}/images` — upload a JPG, PNG, or WebP product image (maximum 10 MB)
- `/api/admin/accounts`, `/api/admin/notices`, `/api/admin/orders`, `/api/admin/reports`, `/api/admin/logs` — administration pages
- `/api/staff/summary`, `/api/staff/handovers` — staff dashboard and shift handovers

Authentication uses the HTTP session cookie. The frontend should call the API through the Vite `/api` proxy and keep requests same-origin.

Product images are written to `UPLOAD_DIRECTORY` (default `backend/uploads/`) and exposed under `/uploads/`. This directory is runtime data and is ignored by Git. A cake must have an image and at least one enabled, priced size before it can be published; individual sizes can be disabled when a cake is only sold in one size.

`PICKUP_CODE_KEY` must be a private, stable Base64-encoded 32-byte key. Keep it outside Git and back it up securely; changing it prevents the server from decrypting pickup codes already issued to customers.

- `GET /api/slots?date=YYYY-MM-DD` — public slot availability
- `/api/admin/slots` — administrator slot and booking-day management
- `POST /api/orders`, `GET /api/orders`, `GET /api/orders/{id}`, `POST /api/orders/{id}/cancel` — customer reservations
- `GET /api/staff/orders`, `POST /api/staff/orders/{id}/accept`, `POST /api/staff/orders/{id}/ready`, `POST /api/staff/pickup/confirm` — staff production and pickup workflow
