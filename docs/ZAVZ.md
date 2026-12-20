<p align="center">
  <img src="zavz/banner.svg" alt="ZAVZ" width="720">
</p>

# ZAVZ

Download ZAVZ from the [latest ZAVZ release](https://github.com/opZywl/Zavz/releases/latest). Use `ZAVZ.exe` or the Windows setup from that page.

Download the Inject JAR from the [latest FDPClient release](https://github.com/SkidderMC/FDPClient/releases/latest). The file name is `fdpclient-inject-<version>.jar`.

The same Inject JAR loads FDPClient into official Lunar Client **1.8.9** and Forge **1.8.9**.

<p align="center">
  <img src="zavz/inject.svg" alt="JAR to ZAVZ to the running game" width="720">
</p>

ZAVZ includes the DLL. No `-javaagent` argument is needed. You can rename the JAR. ZAVZ recognizes its contents. Keep it at the selected location, and select it again if you move or update it. Older startup-only bundles need a current build before a running game can load them.

If FDPClient is already loaded in that game process, restart the game before loading another build.

## Lunar Client 1.8.9

1. Open Lunar Client 1.8.9. The menu, singleplayer, and multiplayer are all fine.
2. In ZAVZ, open **JAR**, choose the FDPClient Inject JAR, and click **Save selection**.
3. Click **Inject**, then **Inject into running Lunar**. Select the Lunar process and click **Inject**.
4. Wait for ZAVZ to confirm that FDPClient loaded.

Loading during startup stays available through **Watch next Lunar startup**.

## Forge 1.8.9

Forge uses the same Inject JAR and the same ZAVZ flow.

1. Start Forge 1.8.9 and wait until the main menu is open.
2. In ZAVZ, open **JAR**, choose the FDPClient Inject JAR, and click **Save selection**.
3. Click **Inject** and select the running Forge process.
4. Wait for ZAVZ to confirm that FDPClient loaded.

Open the ClickGUI with **Right Control**, unless you saved another key.

Known issue: the NextGen browser can still log native browser errors.
