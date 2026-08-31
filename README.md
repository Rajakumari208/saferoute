# SafeRoute 🛡️

**SafeRoute** is an AI-powered personal safety navigation and emergency tracking mobile application built for Android, coupled with a Python FastAPI backend for safety routing analytics and Firestore cloud integrations.

## 🚀 Key Features

- 📍 **Safety Navigation & Route Scoring**: Real-time safe route calculations incorporating community incident reports and safety metrics.
- 🚨 **Emergency SOS & Contacts**: Instant alert triggering with emergency contact notifications and live location sharing.
- 👥 **Companion Viewers (Live Tracking)**: Allows trusted companions to track live user location during trips.
- 📣 **Community Safety Reports**: User-submitted incident flags with confirmation and dispute voting.
- 📊 **ML Route Choice Dataset Logging**: Firestore-backed route logging for continuous safety score learning.

## 🏗️ Project Architecture

- **Mobile Application**: Kotlin / Jetpack Compose Android Application (`/app`)
- **Backend API**: Python FastAPI application for safety algorithms and ML model serving (`/backend`)
- **Database & Security**: Firebase Firestore with fine-grained security rules (`firestore.rules`)

## 🛠️ Getting Started

### Android App
1. Open the project root folder in **Android Studio**.
2. Sync Gradle files (`build.gradle.kts`).
3. Build & Run on an Android Emulator or physical device (API level 26+).

### Backend Server
1. Navigate to the backend directory:
   ```bash
   cd backend
   ```
2. Create and activate a virtual environment:
   ```bash
   python -m venv venv
   source venv/bin/activate  # On Windows: venv\Scripts\activate
   ```
3. Install dependencies:
   ```bash
   pip install -r requirements.txt
   ```
4. Run the development server:
   ```bash
   uvicorn app.main:app --reload
   ```

## 📜 License
This project is proprietary and confidential.
