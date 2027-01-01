# UK Filament Alerts (first version)

1. Put these files in a **public** GitHub repository, on the `main` branch.
2. Actions tab: run **Check prices**. The log shows "ok" or an error for each shop.
3. Actions tab: run **Build app**, then download `filament-alerts-apk` from the finished run.
4. Unzip it on your Android phone and open the APK (allow installing from that source).

Prices are checked every 2 hours (GitHub may run late); the phone looks for changes hourly.

Not covered yet: Amazon, Bambu, Joybuy, discount codes and multi-buy discounts.
Each build is signed with a new test key, so uninstall the old app before installing a newer one.
