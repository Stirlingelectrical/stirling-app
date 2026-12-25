import re,sys
p='android/app/src/main/AndroidManifest.xml'
s=open(p).read()
perms=['CAMERA','RECORD_AUDIO','MODIFY_AUDIO_SETTINGS','ACCESS_FINE_LOCATION','ACCESS_COARSE_LOCATION','ACCESS_BACKGROUND_LOCATION','FLASHLIGHT','READ_CONTACTS','WRITE_CONTACTS','READ_CALL_LOG','READ_SMS','BLUETOOTH_CONNECT','POST_NOTIFICATIONS','FOREGROUND_SERVICE','FOREGROUND_SERVICE_LOCATION']
add=''.join('    <uses-permission android:name="android.permission.%s" />\n'%x for x in perms if ('android.permission.'+x) not in s)
add+='    <uses-permission android:name="android.permission.BLUETOOTH" android:maxSdkVersion="30" />\n'
add+='    <queries><package android:name="com.tsheets.android.hammerhead" /></queries>\n'
s=s.replace('</manifest>',add+'</manifest>')
rcv='''        <receiver android:name=".TruckReceiver" android:exported="true">
            <intent-filter>
                <action android:name="android.bluetooth.device.action.ACL_CONNECTED" />
                <action android:name="android.bluetooth.device.action.ACL_DISCONNECTED" />
            </intent-filter>
        </receiver>
'''
rcv+='''        <receiver android:name=".GeofenceReceiver" android:exported="false" />
        <service android:name=".TrackService" android:foregroundServiceType="location" android:exported="false" />
        <activity-alias android:name=".WallCam" android:targetActivity=".MainActivity" android:label="Wall cam" android:exported="true" android:icon="@mipmap/ic_launcher">
            <intent-filter>
                <action android:name="android.intent.action.MAIN" />
                <category android:name="android.intent.category.LAUNCHER" />
            </intent-filter>
        </activity-alias>
'''
s=s.replace('</application>',rcv+'    </application>')
open(p,'w').write(s)
print(s)
