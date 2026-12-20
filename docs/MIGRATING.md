# Migrating from the old app (v1/v2)

Version 3.0 has a new application ID, `io.github.satyanshs.digitaldiary`. The old app (`androidsamples.java.DigitalDiary`, versions 1.0 and 2.0) is a separate app on your phone, and v3.0 cannot read its data directly. Move your diary with a backup file:

1. **In the old app**, open the overflow menu on the home screen and choose Export Data. It writes `DigitalDiary/diary.csv` to the root of the phone's shared storage. On Android 11 and newer the old app first asks for "All files access"; allow it, then tap Export Data again.
2. **Install Digital Diary 3.0** (see [BUILDING.md](BUILDING.md#build-run-and-test)) and open it.
3. **Set your PIN** and security question in the first-run setup.
4. In v3.0, go to **Settings > Import backup** and pick `DigitalDiary/diary.csv` in the file picker.
5. The app warns that this is an **unencrypted older backup** and says how many entries it contains. Choose **Import**.
6. Check that your months and entries are there, then go to **Settings > Export backup** and save an encrypted `.ddbackup` file somewhere safe. Remember its backup password.
7. **Delete the plain `DigitalDiary/diary.csv`** with a file manager: anyone or any app with storage access can read it.
8. **Uninstall the old app.** Uninstalling deletes its database, so do this only after step 6.

Both old formats import: the v2.0 CSV with a header row, and the v1.0 file with `==>>` between fields.
