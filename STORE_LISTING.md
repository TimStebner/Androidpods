# Google Play Store Listing

## Release track

- Version: `0.2.0-alpha` (`versionCode 2`)
- Initial rollout: Internal testing, then Closed testing
- Promotion: Promote the same reviewed app bundle; do not rebuild between tracks

## Listing

**App name:** AdaptPods

**Short description:** Two worlds. One experience. Battery, widgets and controls for your earbuds.

**Full description:**

Two worlds. One experience.

AdaptPods is an independent, open-source companion app that brings more of your wireless earbuds to Android. No root and no account needed.

BATTERY AT A GLANCE
• Battery level for the left earbud, right earbud and charging case, with charging status
• Home screen widget
• Battery pop-up and notifications when your earbuds connect
• Quick Settings tile

CONTROLS
• Pause playback when you take an earbud out and, if you like, resume when you put it back
• Set press speed and press-and-hold duration
• Nod to answer a call, shake your head to decline it
• Watch your head motion live
• Play a locating sound on the left, right or both earbuds

MADE FOR ANDROID
Material 3 Expressive design with light, dark and dynamic color themes.

PRIVATE BY DESIGN
No account, no ads, no analytics. The app has no internet permission, so your Bluetooth and motion data stay on your phone.

COMPATIBILITY
• Requires Android 16 or newer
• Made to work with AirPods
• Press settings, head gestures, motion view and locating sound: AirPods 4 (without ANC)
• Other recognized AirPods models: battery status and ear detection, not yet tested on real hardware
• Behavior can differ between phones and earbud firmware versions
• Phone permission is only needed for answering and declining calls with head gestures

Open source under GPL-3.0-or-later.

AdaptPods is not affiliated with, endorsed by or sponsored by Apple Inc. or Google LLC. AirPods is a trademark of Apple Inc. Android is a trademark of Google LLC.

**Privacy policy:** <https://github.com/TimStebner/Androidpods/blob/main/PRIVACY.md>

## Data safety declaration

- Data collected or shared off-device: **None**
- Accounts: **None**
- Advertising or analytics: **None**
- Bluetooth identifiers and AirPods packets: processed locally for association and features
- Phone state: processed locally only for optional head-gesture call controls
- Raw packet logging: debug builds only, disabled by default, explicit opt-in
- Deletion: clear app storage or uninstall Androidpods

## Permission and policy review notes

- Bluetooth permissions support Companion Device Manager association and local AAP transport.
- Phone permissions support optional answer/decline head gestures; no audio, numbers, contacts,
  or call history are recorded.
- `POST_PROMOTED_NOTIFICATIONS` supports the optional Live Update chip (battery level in the
  status bar) for the local battery notification; no data leaves the device.
- `HiddenApiBypass` is used for the non-SDK Classic L2CAP socket required by AAP. A rejected
  non-SDK or permission review is a hard Play release blocker.
