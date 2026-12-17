# Using the action bar

## Menus

A menu opens beside its button. It is centered on the bar if it is longer than the bar.

- The current state is highlighted and stays live.
- A choice acts and closes the menu. Releasing the slider moves the cover and keeps the menu open.
- A tap elsewhere, or 30 seconds without a touch, closes it.
- A select's menu lists its options in Home Assistant's order and scrolls past six. Picking one only sets the select. Use a Home Assistant automation or script triggered by the change to do more.

<p align="center"><img src="images/menu-select.png" alt="The menu for an input select, with the current option marked" width="560"></p>

A long press acts at once, without a menu: it opens, closes or stops a cover, and locks or unlocks a lock. On a select it does nothing. On other buttons it does what a tap does.

A call is sent once and never retried, since a timed-out call may still have arrived. If a call fails, the plugin's page says why. Buttons for unavailable entities ignore taps.

## Hiding the bar

Swipe the bar toward its edge to hide it behind a small chevron tab. Swipe or tap the tab to bring it back. The dashboard keeps clear of the tab only.

Map **Show action bar**, **Hide action bar** and **Toggle action bar** to a gesture or the kiosk drawer under the plugin's **Actions**.

## Questions

**A button shows a generic icon.** Community icon packs such as `phu:` aren't available to plugins, so the bar picks an icon for the entity's kind. Choose another icon on the item to change it.

**An entity is missing from the list.** Unhide it under **Settings > Entities** in Home Assistant.

**Does it work with Fleet Management?** Yes, but a profile syncs all of a plugin's settings, so every kiosk gets the same items. For per-room buttons, leave Action bar out of the profile's **Plugins** row and install it on each kiosk.

**The plugin's page says an entity was not found.** Kiosk Satellite's Home Assistant user can't see it, or it was renamed. Pick it again.

**Does it work with the navigation bar?** Yes. Put the navigation bar along the bottom and the action bar on the right. The dashboard keeps clear of both.
