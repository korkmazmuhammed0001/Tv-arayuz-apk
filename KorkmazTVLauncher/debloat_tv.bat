@echo off
chcp 65001 >nul
echo ============================================
echo   KORKMAZ TV - Yerlesik Uygulama Kapatici (ADB)
echo ============================================
echo.
set /p TVIP="TV IP adresini girin (orn: 192.168.1.25): "
adb connect %TVIP%:5555
echo.
echo Ornek komutlar:
echo   adb shell pm disable-user --user 0 com.amazon.amazonvideo.livingroom
echo   adb shell pm enable --user 0 com.amazon.amazonvideo.livingroom   (geri acmak icin)
echo.
echo DIKKAT: Android'in ana ekranini ve tanimadiginiz sistem uygulamalarini kapatmayin.
echo.
set /p PKG="Kapatilacak uygulamanin paket adini girin: "
adb shell pm disable-user --user 0 %PKG%
echo.
pause
