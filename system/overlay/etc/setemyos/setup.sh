#!/system/bin/sh
# SetemyOS first-boot helper.
#  * marks the system as provisioned so the Google setup wizard does not take over
#  * makes the Setemy desktop the default home surface
#  * grants the system UI the appops it needs and starts it
# Safe to run repeatedly. Run once after the first boot:
#     adb shell sh /system/etc/setemyos/setup.sh
until [ "$(getprop sys.boot_completed)" = "1" ]; do sleep 2; done
sleep 5

settings put global device_provisioned 1
settings put secure user_setup_complete 1
pm disable-user --user 0 com.google.android.setupwizard >/dev/null 2>&1

cmd package set-home-activity com.setemy.os.launcher/.LauncherActivity
appops set com.setemy.os.shell SYSTEM_ALERT_WINDOW allow
appops set com.setemy.os.shell WRITE_SETTINGS allow
pm grant com.setemy.os.shell android.permission.WRITE_SECURE_SETTINGS 2>/dev/null
pm grant com.setemy.os.shell android.permission.POST_NOTIFICATIONS 2>/dev/null
pm grant com.setemy.os.shell android.permission.CAMERA 2>/dev/null
cmd notification allow_listener com.setemy.os.shell/com.setemy.os.shell.NotifListener 2>/dev/null

am start -n com.setemy.os.shell/.MainActivity
