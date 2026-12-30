# Samoedra BiSA

Native Android project foundation. Package: `com.samoedra.bisa`.

## Current implementation
- Kotlin + Jetpack Compose + Material 3 shell
- Room SQLite database with the required initial relational entities
- Local product listing and product creation
- Product price fields stored as integer Rupiah
- No network permission or server dependency for app startup

## Build
Open this directory in Android Studio (JDK 17, Android SDK 35), allow Gradle sync, then run:
`./gradlew :app:assembleDebug`

This initial source delivery is not yet a complete POS application. Sales transaction workflows, inventory posting, debt settlement, reports, printer, backup/restore, automated tests, and release signing remain to be implemented and verified.
