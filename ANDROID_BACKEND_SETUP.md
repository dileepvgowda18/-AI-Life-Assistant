# Android Backend Configuration

The Android app uses the emulator URL by default:

```text
http://10.0.2.2:5000/
```

To test on a physical Android phone, add the PC's Wi-Fi IPv4 address to
`local.properties`:

```properties
PHYSICAL_BACKEND_URL=http://192.168.1.100:5000/
```

Replace `192.168.1.100` with the IPv4 address shown by `ipconfig`.
Keep the computer and phone on the same Wi-Fi network. Do not expose port 5000
to the public internet.

After changing `local.properties`, rebuild or re-sync the Android project.
The emulator remains the fallback when `PHYSICAL_BACKEND_URL` is blank.
