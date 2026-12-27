# What works without root, and what cannot

## Works

| Function | How | How the app knows it worked |
|---|---|---|
| Do Not Disturb in a session | `NotificationManager.setInterruptionFilter` | Reads the filter back every 2 seconds |
| Pause background sync | `ContentResolver.setMasterSyncAutomatically` | Reads it back every 2 seconds |
| Display rate | `preferredRefreshRate` on the session's window | Compares with the display's current rate |
| Brightness | `screenBrightness` on the session's window | It cannot. The report says "Asked", never "On" |
| Edge protection | Two overlay strips that take the touches | Checks that both windows are attached |
| Floating panel | Overlay window | Checks that the window is attached |
| Temperature, battery | Battery broadcast | Read directly |
| Slowdown level | `PowerManager.currentThermalStatus` | Read directly |
| Free RAM | `ActivityManager.MemoryInfo` | Read directly |
| CPU | `/proc/stat`, else clock speed from `/sys` | Says which of the two it is, or that it is hidden |
| GPU name, API, anisotropy | Asks the OpenGL driver | Read directly |
| Games | Launcher query and the developer's own "game" flag | Opens them with their launch intent |

## Impossible, so not in the app

| Function | Why |
|---|---|
| FPS of a game | Android gives it only to the system |
| Raising the FPS limit of a game | The limit is inside the game |
| GPU settings of another game (resolution, filtering, LOD, multithreading) | No API; only Xiaomi's Game Turbo has the rights |
| Touch sensitivity, gesture tracking, stabilization | Belong to Xiaomi's touch driver |
| Writing sensitivity into Free Fire | Would mean changing the game. Set the values by hand |

v6 kept ten of these as saved notes. v7 removed them, because a switch that changes nothing looks like one that does.

## Permissions

| Permission | For | Without it |
|---|---|---|
| Show over other apps (`SYSTEM_ALERT_WINDOW`) | Panel, edges, display rate, brightness | Games still start; the report says "not allowed yet" |
| Do Not Disturb (`ACCESS_NOTIFICATION_POLICY`) | Silence in a session | Nothing is silenced |
| Notifications (`POST_NOTIFICATIONS`) | End a session or show the panel from the notification | Use the app |
| `READ_SYNC_SETTINGS`, `WRITE_SYNC_SETTINGS` | Pause sync | Given at install |
| `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_SPECIAL_USE` | Keeps the session alive | Given at install |

There is no internet permission. Nothing leaves the phone.
