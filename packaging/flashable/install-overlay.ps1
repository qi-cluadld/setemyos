# Apply the SetemyOS system layer over adb (emulator or a rooted device).
#   adb root; adb remount
#   powershell -File install-overlay.ps1 -Serial <serial>
param([string]$Serial = '')
$ErrorActionPreference = 'Continue'
$adb = if ($env:ANDROID_HOME) { "$env:ANDROID_HOME\platform-tools\adb.exe" } else { 'adb' }
$target = @()
if ($Serial) { $target = @('-s', $Serial) }

& $adb @target root
& $adb @target wait-for-device
& $adb @target remount

& $adb @target push system/media/bootanimation.zip /system/media/bootanimation.zip
& $adb @target push system/etc/setemyos/version /system/etc/setemyos/version
& $adb @target push system/etc/setemyos/setup.sh /system/etc/setemyos/setup.sh
& $adb @target push system/etc/permissions/60-setemyos.xml /system/etc/permissions/60-setemyos.xml
foreach ($p in 'SetemyLauncher', 'SetemyShell', 'SetemySettings') {
    & $adb @target shell "mkdir -p /system/priv-app/$p"
    & $adb @target push "system/priv-app/$p/$p.apk" "/system/priv-app/$p/$p.apk"
}
& $adb @target shell "chmod 755 /system/etc/setemyos/setup.sh; chmod 644 /system/media/bootanimation.zip; restorecon -RF /system/priv-app /system/etc/setemyos /system/etc/permissions"
& $adb @target reboot
Write-Host 'flashed - after boot run: adb shell sh /system/etc/setemyos/setup.sh'
