@echo off
call npm install
if not exist android call npx cap add android
call node scripts\patch-android.js
call npx cap sync android
call npx cap open android
echo.
echo Android Studio will open. Use: Build ^> Build Bundle(s) / APK(s) ^> Build APK(s)
pause
