# AAPT2 automatically generates keep rules for all manifest-declared
# Activities, Services, BroadcastReceivers, and TileServices.
# Keep custom rules minimal so R8 can shrink and optimize private members.
-keepattributes *Annotation*
