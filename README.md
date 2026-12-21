<div align="center">

<img src="assets/icon.png" alt="Action bar" width="96">

# Action bar for Kiosk Satellite

### Run your home from any page, in one tap.

<p>
<a href="https://github.com/jxlarrea/kiosk-satellite"><img src="https://img.shields.io/badge/Kiosk%20Satellite-2026.10.25%2B-41BDF5.svg" alt="Kiosk Satellite 2026.10.25 or newer"></a>
<a href="https://github.com/dimatx/kiosk-satellite-action-bar/releases/latest"><img src="https://img.shields.io/github/v/release/dimatx/kiosk-satellite-action-bar?label=Release&color=e2702f" alt="The latest release"></a>
<a href="https://github.com/dimatx/kiosk-satellite-action-bar/blob/main/LICENSE"><img src="https://img.shields.io/badge/License-Apache--2.0-green.svg" alt="Apache-2.0 license"></a>
</p>

A [Kiosk Satellite](https://github.com/jxlarrea/kiosk-satellite) plugin that keeps a bar of Home Assistant buttons on top of every page, each showing live state.

<p>
<a href="https://kiosksatellite.com/redirect/plugin/?repository=dimatx/kiosk-satellite-action-bar"><img src="https://kiosksatellite.com/img/badges/plugin-add.svg" alt="Install in Kiosk Satellite"></a>
</p>

<p>
<a href="#get-started">Get started</a> &middot;
<a href="#what-it-shows">What it shows</a> &middot;
<a href="#settings">Settings</a> &middot;
<a href="https://github.com/dimatx/kiosk-satellite-action-bar/blob/main/CHANGELOG.md">Changelog</a> &middot;
<a href="#contributing">Contributing</a>
</p>

<p>
<img src="docs/images/rail.png" alt="A rail of action buttons beside a dashboard" width="760">
</p>

</div>

## Features

| Editing an item | Along the bottom |
| :---: | :---: |
| <img src="docs/images/editor.png" alt="Editing an item" width="300"> | <img src="docs/images/bottom.png" alt="Action bar along the bottom of the screen" width="360"> |
| Pick an entity and save. Label and icon fill in themselves | A rail down either side, or a bar along the top or bottom |

| Shades and locks | Out of the way |
| :---: | :---: |
| <img src="docs/images/menu-cover.png" alt="Shade menu with Open, Stop and Close and a position slider" width="150"> <img src="docs/images/menu-lock.png" alt="Lock menu with Lock and Unlock" width="100"> | <img src="docs/images/tab.png" alt="Bar hidden behind a small tab" width="360"> |
| A tap opens a menu beside the button | Swipe the bar behind a small tab |

Also built in:

- 💡 **Live state.** Buttons light up while an entity is on or open, and dim when it is unavailable.
- ⏳ **Pending taps.** A button shows your tap until Home Assistant confirms it.
- ⚠️ **Warning colors.** An unlocked lock or open garage stands out.
- 🙈 **Hide on demand.** Hide the bar on the pages and screens you choose.
- 📐 **Dashboard stays clear.** The dashboard ends beside the bar.

<details>
<summary><b>Every feature in detail</b></summary>

- **Control from anywhere.** The bar stays on top of every page of your Kiosk Satellite wall panel.
- **See state at a glance.** Buttons light up while an entity is on or open, dim when unavailable, and show a pending tap until Home Assistant confirms.
- **Fine control where it counts.** Shades, locks and selects open a menu beside the button. Shades add a position slider when the entity reports one.
- **Up to 16 items.** One entity each. Leave **Label** and **Icon** empty to fill them in from the entity, using Home Assistant's icon when it is an MDI icon.
- **Reorder freely.** Drag items on the kiosk, or use the arrows in Remote Admin.
- **Four positions.** A rail down the right or left, or a bar along the top or bottom. Names wrap to two lines.
- **Swipe to hide.** Tuck the bar behind a small tab, and bring it back with a swipe.
- **Hide where you choose.** Pick pages and screens to hide on, or show the bar only over camera views.
- **Pairs with the Navigation bar.** With the [Navigation bar](https://github.com/dimatx/kiosk-satellite-navbar), the dashboard keeps clear of both.

See [docs/usage.md](docs/usage.md) for menus, long press, hiding and FAQ.

</details>

## Get started

You need Kiosk Satellite **2026.10.25** or newer and a Home Assistant connection. Some features need a newer Kiosk Satellite: Scale UI support (2026.10.30), hidden entities in the picker (2026.10.41), screen-specific hiding (2026.11.14).

1. **Install it.** Use the install badge above, or add `https://github.com/dimatx/kiosk-satellite-action-bar` under **Settings → Plugin Manager → Add plugin**.
2. **Turn it on.** Enable the plugin on each kiosk, then turn on **Action bar** and open it.
3. **Add an item.** Tap **Add item**, pick an entity and tap **Save**. Its button appears on the right edge.
4. **Adjust.** Change settings any time, on the kiosk or in Remote Admin.

## What it shows

An unlocked lock or open garage shows in a warning color. A tap does:

| Entity | A tap |
| --- | --- |
| Light, switch, fan, input boolean, automation, siren, humidifier | Toggles it |
| Shade, blind, curtain, garage door, gate, other cover | Menu: Open, Stop, Close, plus a position slider if reported |
| Lock | Menu: Lock, Unlock |
| Input select, select | Menu of its options |
| Script | Starts it |
| Scene | Activates it |
| Button, input button | Presses it |
| Media player | Plays or pauses |
| Anything else | Nothing; the button still shows state |

## Settings

<p align="center"><img src="docs/images/settings.png" alt="Action bar settings page" width="480"></p>

<details>
<summary><b>Every setting</b></summary>

| Setting | What it does |
| --- | --- |
| Position | Right, Left, Top or Bottom |
| Labels | Always, or Never for icons only |
| Size | 80% to 140%, on top of **Scale UI** |
| Opacity | How much of the dashboard shows through |
| Swipe to hide | Start visible, Start hidden or Off |
| Hide after | Seconds without a tap before hiding. 0 keeps it visible |
| Keep the dashboard clear | Dashboard ends beside the bar. On by default |
| Show the bar | Everywhere, or Only over camera views (ignores **Hide the bar on**; optionally one view). Needs 2026.11.14 |
| Hide the bar on | Pages to hide on. A bare page such as `energy` covers its sub-pages |
| Hide on screens | Camera views, Calendar, Music Library, alarms, app launcher, Call a kiosk, Now Playing, other overlay pages. Needs 2026.11.14. With **Now Playing** off, the bar still steps aside where it would cover Now Playing's controls (2026.12.16) |
| Popups and dialogs | Hide over native popups and more info dialogs. On by default. Needs 2026.12.8 |

</details>

## Where data goes

Action bar talks only to your Home Assistant through Kiosk Satellite's connection. It never sees a token and sends nothing anywhere else.

## Contributing

- **Test:** `python3 tools/test.py` (needs a JDK, Python 3 and the Android SDK via `ANDROID_HOME`)
- **Build:** `python3 tools/build.py` (writes a ZIP to `dist/`)
- **Release:** publish a `vX.Y.Z` release and the **Release** workflow attaches the assets. Never upload them by hand ([docs/releasing.md](docs/releasing.md)).
- **More:** [changelog](CHANGELOG.md) and [Issues](https://github.com/dimatx/kiosk-satellite-action-bar/issues).

## More Kiosk Satellite plugins

- [Navigation bar](https://github.com/dimatx/kiosk-satellite-navbar) — navigation for pages, menus and camera views
- [Live notifications](https://github.com/dimatx/kiosk-satellite-live-notifications) — rotating entity updates on dashboards and screensavers
- [Uptime card](https://github.com/dimatx/kiosk-satellite-uptime-card) — monitor status at a glance
- [Door card](https://github.com/dimatx/kiosk-satellite-door-card) — door and lock status at a glance
- [Leak card](https://github.com/dimatx/ks-leak-card) — leak and battery status at a glance
- [Vehicle card](https://github.com/dimatx/kiosk-satellite-vehicle-card) — battery, charging and controls for your car
- [Battery card](https://github.com/dimatx/kiosk-satellite-battery-card) — low and critical batteries at a glance
- [Days until card](https://github.com/dimatx/ks-days-until-card) — countdown to your next event

## Credits

Built for [Kiosk Satellite](https://github.com/jxlarrea/kiosk-satellite) by [@jxlarrea](https://github.com/jxlarrea), from the [plugin template](https://github.com/jxlarrea/kiosk-satellite-plugins). Shares overlay work with the Navigation bar. SDK limits are tracked in [docs/sdk-gaps.md](docs/sdk-gaps.md).

## License

Apache-2.0. See [LICENSE](LICENSE) and [NOTICE](NOTICE).
