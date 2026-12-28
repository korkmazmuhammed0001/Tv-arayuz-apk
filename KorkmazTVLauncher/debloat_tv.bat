@echo off
chcp 65001 >nul
echo ============================================
echo   KORKMAZ TV - Silinmeyen Uygulama Temizleyici (ADB)
echo ============================================
echo.
set /p TVIP="TV IP adresini girin (orn: 192.168.1.25): "
adb connect %TVIP%:5555
echo.
echo Ornek komutlar:
echo   adb shell pm uninstall --user 0 com.amazon.amazonvideo.livingroom
echo   adb shell pm disable-user --user 0 <paket.adi>
echo   adb shell cmd package install-existing <paket.adi>   (geri getirmek icin)
echo.
set /p PKG="Kaldirilacak uygulamanin paket adini girin: "
adb shell pm uninstall --user 0 %PKG%
echo.
pause
