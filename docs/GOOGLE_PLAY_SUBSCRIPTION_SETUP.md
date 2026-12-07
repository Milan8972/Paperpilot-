# PaperPilot Pro — Google Play Console & Backend Verification Setup Guide

## 1. Create the Subscription Product in Google Play Console

1. Open **Google Play Console** → Select **PaperPilot** (`com.aistudio.paperpilot.vkmrqx`).
2. Navigate to **Monetize with Play → Products → Subscriptions → Create subscription**.
3. Set:
   - **Product ID:** `paperpilot_pro_subscription`
   - **Name:** `PaperPilot Pro`

## 2. Configure Base Plans & 50% Discount Offers

Create two base plans under `paperpilot_pro_subscription`:

### A. Yearly PaperPilot Pro (`yearly-base`)
- **Base Plan ID:** `yearly-base`
- **Billing Period:** Yearly (`1 year`), Auto-renewing
- **Original Base Price (India):** `₹5,900.00 / year` (plus localized pricing for other regions)
- **Add Offer #1 (50% Discount + Optional 7-Day Free Trial):**
  - **Offer ID:** `yearly-50-off`
  - **Offer Tags:** `trial-7d`, `discount-50`
  - **Eligibility:** New customer acquisition (Google Play automatically checks trial eligibility)
  - **Phase 1 (Optional Free Trial):** `7 days`, `₹0.00`
  - **Phase 2 (Discounted Price):** `₹2,950.00 / year` (50% off ₹5,900/year)
  - Note: PaperPilot automatically displays `"Start 7-Day Free Trial"` ONLY when Google Play returns the 7-day trial phase for an eligible user, and `"Subscribe Now"` otherwise.

### B. Monthly PaperPilot Pro (`monthly-base`)
- **Base Plan ID:** `monthly-base`
- **Billing Period:** Monthly (`1 month`), Auto-renewing
- **Original Base Price (India):** `₹690.00 / month`
- **Add Offer #1 (50% Discount):**
  - **Offer ID:** `monthly-50-off`
  - **Offer Tags:** `discount-50`
  - **Phase 1 (Discounted Price):** `₹345.00 / month` (50% off ₹690/month)

> **Pricing Integrity Rule:** PaperPilot reads live prices directly from Google Play Billing and computes the crossed-out original price and `50% OFF` badge ONLY when Google Play returns both the higher base plan price and the lower discounted offer price.

## 3. Deploy the Secure Verification Backend (`backend/subscription-verifier/`)

1. In Google Cloud Console, enable **Google Play Android Developer API**.
2. Create a Service Account and grant it **View financial data, orders, and cancellation survey responses** + **Manage orders and subscriptions** in Play Console → **Users and permissions**.
3. Deploy `backend/subscription-verifier/` to Cloud Run / Node.js 20+ HTTPS host with environment variables from `backend/subscription-verifier/.env.example`:
   - `GOOGLE_PLAY_PACKAGE_NAME=com.aistudio.paperpilot.vkmrqx`
   - `GOOGLE_PLAY_PRODUCT_ID=paperpilot_pro_subscription`
   - `GOOGLE_PLAY_SERVICE_ACCOUNT_JSON=<service-account-json>`
   - `FIREBASE_PROJECT_ID=<your-firebase-project-id>`
   - `FIRESTORE_DATABASE_ID=ai-studio-android-paperpil-382a8b5e-b9ab-40ed-981b-063bc7324b3b`
   - `RTDN_PUBSUB_AUDIENCE=https://<your-deployed-host>/api/subscriptions/rtdn`
4. Pass your deployed HTTPS backend URL when building the release APK/AAB:
   ```bash
   SUBSCRIPTION_API_BASE_URL=https://your-verifier-host.run.app ./gradlew :app:assembleRelease
   ```
   (Do NOT place service account credentials in `.env` or the Android APK.)

## 4. Configure Real-Time Developer Notifications (RTDN)

1. Create a Google Cloud Pub/Sub topic (e.g., `paperpilot-play-rtdn`) and grant `google-play-developer-notifications@system.gserviceaccount.com` the **Pub/Sub Publisher** role.
2. Add a Push Subscription pointing to `https://<your-deployed-host>/api/subscriptions/rtdn` with OIDC authentication enabled.
3. Paste the topic name into Play Console → **Monetization setup → Real-time developer notifications**.

## 5. Testing in Play Console

1. Upload the signed AAB to the **Internal testing** track.
2. Add test Google accounts under Play Console → **Settings → License testing**.
3. Verify monthly/yearly purchases, 7-day trial eligibility, cancellation (active until expiration), renewal, pending payment (slow test card), declined card, restore purchase, and cross-device sign-in sync.
