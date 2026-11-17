::WIN BATCH SCRIPT

:: CHANGE THESE
set app_package=kz.qurity.mdm.launcher
set dir_app_name=MDMAgent
set MAIN_ACTIVITY=MainActivity

set ADB="%LOCALAPPDATA%\Android\sdk\platform-tools\adb.exe"
::ADB_SH="%ADB% shell" # this script assumes using `adb root`. for `adb su` 


set path_sysapp=/system/priv-app
rem set apk_host=C:\Qurity\qurity-mdm-android\app\build\outputs\apk\opensource\debug\app-opensource-debug.apk
set apk_host=C:\Qurity\qurity-mdm-android\app\opensource\release\app-opensource-release.apk
set apk_name=%dir_app_name%.apk
set apk_target_dir=%path_sysapp%/%dir_app_name%
set apk_target_sys=%apk_target_dir%/%apk_name%

:: Delete previous APK
rem del %apk_host%


set ADB_SH=%ADB% shell su -c
rem set ADB_SH=%ADB% shell su 0
:: Install APK: using adb su
rem %ADB_SH% pm uninstall --user 0 kz.qurity.mdm.launcher
%ADB_SH% mount -o rw,remount /
rem %ADB_SH% rm -rf %apk_target_dir%
%ADB_SH% chmod 777 /system/lib/
%ADB_SH% mkdir -p /sdcard/tmp
%ADB_SH% mkdir -p %apk_target_dir%
%ADB% push %apk_host% /sdcard/tmp/%apk_name% 
%ADB_SH% mv /sdcard/tmp/%apk_name% %apk_target_sys%
%ADB_SH% rmdir /sdcard/tmp

:: Give permissions
%ADB_SH% chmod 755 %apk_target_dir%
%ADB_SH% chmod 644 %apk_target_sys%

::Unmount system
%ADB_SH% mount -o remount,ro /
%ADB_SH% pm install -g  --user 0 /system/priv-app/MDMAgent/MDMAgent.apk
:: Stop the app
%ADB% shell am force-stop %app_package%

:: Re execute the app
%ADB% shell am start -n "%app_package%/%app_package%.ui.%MAIN_ACTIVITY%" -a android.intent.action.MAIN -c android.intent.category.LAUNCHER