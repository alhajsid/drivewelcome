# DriveWelcome Privacy Policy

Last updated: 31 December 2026

DriveWelcome is a free, open-source car head-unit launcher. It has no
ads, no analytics, no user accounts, and no tracking of any kind.

## Data stored on your device

The following stays only on your device and is never transmitted to us
or any third party:

- Your name and car name (for the welcome greeting)
- Your car photo and startup logo image, if you add them
- Your settings (theme, colour, greeting, shortcuts)
- Your OBD2 adapter selection and trip/fuel estimates
- Cached map tiles

## Network use

- **Map tiles:** when you view the map, the app downloads map tiles from
  OpenStreetMap (tile.openstreetmap.org). This sends your IP address and
  the tile coordinates being viewed to OpenStreetMap, as with any map.
  Your GPS location itself is never sent anywhere.
- **Car photo upload:** when you open the QR upload screen, the app runs
  a temporary local web server on your Wi-Fi network so your phone can
  send a photo directly to the head unit. The photo travels only over
  your local network, protected by a one-time token in the QR code, and
  the server stops when you leave the screen.

## Permissions

- **Bluetooth:** to connect to your ELM327 OBD2 adapter.
- **Location:** to show your position on the map. Never leaves the device.
- **Music library:** to list and play songs stored on the device.
- **Notification access (optional):** to show and control now-playing
  music from other apps. Notification contents are not read, stored, or
  transmitted — only media-session title/artist/artwork is displayed.
- **Boot completed:** to show the welcome greeting when the car starts.
- **Query all packages:** a launcher must list your apps, including
  system apps (such as Android Auto receivers) that have no launcher icon.

## Contact

Open an issue on the GitHub repository:
https://github.com/alhajsid/drivewelcome
