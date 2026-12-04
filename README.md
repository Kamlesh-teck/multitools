# Smart Tools Pro

Native Android utility suite built with Kotlin, Jetpack Compose, Material 3, Room, DataStore, CameraX, ML Kit, PDFBox, and AndroidX Media3.

## Local Setup
1. Open the root `SmartToolsPro` folder in Android Studio (Ladybug or newer).
2. Let Gradle sync using JDK 17.
3. Optional: Generate the local Gradle wrapper files by running `gradle wrapper --gradle-version 8.10.2`.

## Upload to GitHub & Build APK via GitHub Actions
1. Create a new repository on GitHub (e.g., `SmartToolsPro`).
2. Push your local project:
   ```bash
   git init
   git add .
   git commit -m "Initial Smart Tools Pro setup"
   git branch -M main
   git remote add origin [https://github.com/](https://github.com/)<YOUR_USERNAME>/SmartToolsPro.git
   git push -u origin main