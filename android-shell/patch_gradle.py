p='android/app/build.gradle'
s=open(p).read()
add="""android {
    signingConfigs {
        stirling {
            storeFile file('../../debug.keystore')
            storePassword 'android'
            keyAlias 'androiddebugkey'
            keyPassword 'android'
        }
    }
    buildTypes {
        debug { signingConfig signingConfigs.stirling }
    }
"""
assert 'android {' in s
s=s.replace('android {',add,1)
open(p,'w').write(s)
