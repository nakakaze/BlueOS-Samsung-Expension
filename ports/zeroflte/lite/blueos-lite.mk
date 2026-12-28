#
# Part of BlueOS by m89wppy: https://github.com/m89wppy/BlueOS
# BlueOS Lite: what of BlueOS runs on Android 13 without patches. build.sh puts it in vendor/blueos-lite; it is loaded
# through vendor/extra/product.mk, before LineageOS' own config.
#
LITE := vendor/blueos-lite

PRODUCT_PACKAGES += BlueOSLite

# The halo boot animation
TARGET_BOOTANIMATION := $(LITE)/media/bootanimation.zip

# The default wallpaper (WallpaperManager looks here first) and the lock sounds
PRODUCT_COPY_FILES += \
    $(LITE)/media/wallpaper.jpg:$(TARGET_COPY_OUT_PRODUCT)/media/blueos/wallpaper.jpg \
    $(LITE)/media/BlueOS_Lock_Start.ogg:$(TARGET_COPY_OUT_PRODUCT)/media/audio/ui/BlueOS_Lock_Start.ogg \
    $(LITE)/media/BlueOS_Unlock_Start.ogg:$(TARGET_COPY_OUT_PRODUCT)/media/audio/ui/BlueOS_Unlock_Start.ogg \
    $(LITE)/NOTICE:$(TARGET_COPY_OUT_PRODUCT)/etc/blueos/NOTICE
PRODUCT_PRODUCT_PROPERTIES += \
    ro.config.wallpaper=/product/media/blueos/wallpaper.jpg

PRODUCT_PACKAGE_OVERLAYS += $(LITE)/overlay
PRODUCT_ENFORCE_RRO_EXCLUDED_OVERLAYS += $(LITE)/overlay
