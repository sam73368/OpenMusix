<div align="center">

  <img src="assets/openmusix-banner.png" width="640" alt="OpenMusix" />

  <h1>OpenMusix</h1>

  <p><strong>Open-source music player for Android phones, Android TV / Fire TV and low-end devices.</strong></p>

  <p>
    <a href="https://github.com/sam73368/OpenMusix/releases"><b>Download</b></a> •
    <a href="LICENSE"><b>License (GPL-3.0)</b></a> •
    <a href="#credits"><b>Credits</b></a>
  </p>

</div>

## Download

Every push to `main` builds and publishes a release on the [Releases page](https://github.com/sam73368/OpenMusix/releases):

| File | For |
| --- | --- |
| `app-gms-mobile-universal-nightly.apk` | Android phones and tablets |
| `app-gms-tv-armeabi-nightly.apk` | Android TV, Fire TV, TV boxes |
| `app-gms-lite-armeabi-nightly.apk` | Old, low-RAM devices (Android 9+) |

Once installed, the app updates itself from this repository.

## Features

- YouTube Music streaming with optional extra sources (Tidal, Qobuz, Deezer, SoundCloud, Spotify, JioSaavn)
- Plex and Telegram music libraries, local files
- Synced and word-by-word lyrics, animated canvas artwork
- Karaoke: on-device AI voice removal, full-screen lyrics, key, tempo and voice level
- Crossfade and AutoMix, equalizer, bass enhancer
- Android TV interface tuned for remote controls, Chromecast, Android Auto
- Offline downloads with lyrics and canvas

## Credits

OpenMusix is a fork of **[ArchiveTune](https://github.com/rukamori/ArchiveTune)** by Rukamori and its contributors,
itself built on InnerTune, Metrolist and other open-source projects. Huge thanks to all of them.
Karaoke uses the voice separation models [Spleeter](https://github.com/deezer/spleeter) (Deezer, MIT) and UVR-MDX-NET Karaoke 2
([Ultimate Vocal Remover](https://github.com/Anjok07/ultimatevocalremovergui)), as ONNX files published by
[sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx), run with [ONNX Runtime](https://github.com/microsoft/onnxruntime).
The original ArchiveTune README is kept in [README_ARCHIVETUNE.md](README_ARCHIVETUNE.md).

## License

OpenMusix is free software released under the [GNU General Public License v3.0](LICENSE), like ArchiveTune.
The source code of every published build is available in this repository.
