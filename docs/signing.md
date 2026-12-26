# The permanent key of the phone app

Android installs an update only over an app signed with the same key. Until
the repository has a permanent one, every release is signed with a key of its
own, and an update means a copy, removing the app and installing it anew.

Do this once, **before** a release is published. The key never goes into the
repository.

1. Make the key, on a computer with a JDK. It asks for a password: think of a
   long one and keep it in a password manager.

   ```sh
   keytool -genkeypair -keystore moneylog.keystore -storetype PKCS12 \
     -alias moneylog -keyalg RSA -keysize 4096 -validity 10000 -dname "CN=moneylog"
   ```

2. Keep `moneylog.keystore` in two safe places besides this computer. Without
   it or its password no later version installs over the ones before.

3. Give both to GitHub, in the folder with the file. The second command asks
   for the password.

   ```sh
   base64 -w0 moneylog.keystore | gh secret set MONEYLOG_KEYSTORE_BASE64 -R vetalguru/moneylog
   gh secret set MONEYLOG_KEYSTORE_PASSWORD -R vetalguru/moneylog
   gh secret set MONEYLOG_KEY_ALIAS -R vetalguru/moneylog --body moneylog
   ```

   The same is on github.com: Settings → Secrets and variables → Actions.

4. Publish the release. Its phone app is then called `…-android.apk`, with no
   `debug` in the name.

The app with the permanent key is another app for Android than the ones
before it: it is installed beside the old one. Choose the folder with the
copies on its first screen, see that all is there, and then remove the old
one. From then on updates install over it.
