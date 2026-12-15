# Action bar for Kiosk Satellite

<p align="center"><img src="docs/images/rail.png" alt="The action bar as a rail on the right of a dashboard" width="720"></p>

| Along the bottom | Shades and locks | Hidden |
| :---: | :---: | :---: |
| <img src="docs/images/bottom.png" alt="The action bar along the bottom" width="260"> | <img src="docs/images/menu-cover.png" alt="The menu for a shade, with Open, Stop and Close and a position slider" width="150"> <img src="docs/images/menu-lock.png" alt="The menu for a lock, with Lock and Unlock" width="100"> | <img src="docs/images/tab.png" alt="The bar hidden behind a tab" width="260"> |
| A bar along the top or bottom | A tap opens a menu beside the button | Swipe it away behind a small tab |

**One-tap Home Assistant controls for [Kiosk Satellite](https://github.com/jxlarrea/kiosk-satellite) wall panels:** switch lights, open shades or lock doors from any page, with live state on every button. **Requires Kiosk Satellite 2026.10.25 or newer.**

## Install

[![Install in Kiosk Satellite](https://kiosksatellite.com/img/badges/plugin-add.svg)](https://kiosksatellite.com/redirect/plugin/?repository=dimatx/kiosk-satellite-action-bar)

Or add `https://github.com/dimatx/kiosk-satellite-action-bar` under **Settings → Plugin Manager → Add plugin**. Enable the plugin on each kiosk.

Optional newer-version features: Scale UI support (2026.10.30), hidden entities in the picker (2026.10.41), screen-specific hiding (2026.11.14).

## Set up

1. Turn on **Action bar** and open it.
2. Tap **Add item**, pick an entity and tap **Save**.
3. Its button appears on the right edge. Change settings any time, on the kiosk or in Remote Admin.

<p align="center"><img src="docs/images/editor.png" alt="Editing an item" width="420"></p>

Up to 16 items, one entity each. Leave **Label** and **Icon** empty to fill them in from the entity (Home Assistant's icon is used if it is an MDI icon). Drag items to reorder, or use the arrows in Remote Admin.

## What it shows

A button lights up while its entity is on or open, dims when unavailable, and shows a tap as pending until Home Assistant confirms. A tap does:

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

An unlocked lock or open garage shows in a warning color. See [docs/usage.md](docs/usage.md) for menus, long press, hiding and FAQ.

## Settings

<p align="center"><img src="docs/images/settings.png" alt="The Action bar settings page" width="480"></p>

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

## Layout

A rail down the right or left, or a bar along the top or bottom. Names wrap to two lines. With the [Navigation bar](https://github.com/dimatx/kiosk-satellite-navbar), the dashboard keeps clear of both.

## Privacy

Action bar talks only to your Home Assistant, through Kiosk Satellite's connection. It reads the entities you add and calls the matching service on tap. It never sees a token and sends nothing elsewhere.

## Development

```sh
python3 tools/test.py    # tests; needs a JDK, Python 3, Android SDK (ANDROID_HOME)
python3 tools/build.py   # ZIP in dist/
```

Releases: tag `vX.Y.Z` on GitHub and CI builds the assets ([docs/releasing.md](docs/releasing.md)). See [CHANGELOG.md](CHANGELOG.md) and [Issues](https://github.com/dimatx/kiosk-satellite-action-bar/issues).

## More Kiosk Satellite plugins

- [Navigation bar](https://github.com/dimatx/kiosk-satellite-navbar) — navigation for pages, menus and camera views
- [Live notifications](https://github.com/dimatx/kiosk-satellite-live-notifications) — rotating entity updates on dashboards and screensavers
- [Uptime card](https://github.com/dimatx/kiosk-satellite-uptime-card) — monitor status at a glance
- [Leak card](https://github.com/dimatx/ks-leak-card) — leak and battery status at a glance
- [Door card](https://github.com/dimatx/kiosk-satellite-door-card) — door and lock status at a glance

## Credits

Built for [Kiosk Satellite](https://github.com/jxlarrea/kiosk-satellite) by [@jxlarrea](https://github.com/jxlarrea), from the [plugin template](https://github.com/jxlarrea/kiosk-satellite-plugins). Shares overlay work with the Navigation bar. SDK limits are tracked in [docs/sdk-gaps.md](docs/sdk-gaps.md).

## License

Apache-2.0. See [LICENSE](LICENSE) and [NOTICE](NOTICE).
