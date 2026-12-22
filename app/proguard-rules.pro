# Keep Services, Receivers, and Quick Settings Tile intact
-keepattributes *Annotation*
-keepclassmembers class * extends android.app.Service { *; }
-keepclassmembers class * extends android.content.BroadcastReceiver { *; }
-keepclassmembers class * extends android.service.quicksettings.TileService { *; }
