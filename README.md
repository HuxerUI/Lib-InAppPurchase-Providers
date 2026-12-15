# Lib-InAppPurchase-Providers

Optional Android store provider adapters for [HuxerUI Lib-InAppPurchase](https://github.com/HuxerUI/Lib-InAppPurchase). Each provider implements `org.huxerui.lib.inapppurchase.InAppPurchaseProvider` and registers automatically through Java `ServiceLoader` (`META-INF/services`) so applications can attach channel-specific billing adapters per Gradle `productFlavor` without polluting the core library or cross-contaminating store builds.

## Available provider modules

| Module | Android namespace | Provider ID | SDK distribution |
| --- | --- | --- | --- |
| `:provider-huawei-hms` | `org.huxerui.lib.inapppurchase.hms` | `huawei.hms` | Huawei Maven (`com.huawei.hms:iap:6.16.6.306`) |
| `:provider-honor-iap` | `org.huxerui.lib.inapppurchase.honor` | `honor.iap` | Honor Maven (`com.hihonor.mcs:iap-sdk:8.1.6.301`) |
| `:provider-samsung-iap` | `org.huxerui.lib.inapppurchase.samsung` | `samsung.iap` | Bring-Your-Own-AAR (Samsung Galaxy Store IAP SDK v6+) |

Google Play Billing lives in `HuxerUI/Lib-InAppPurchase` (`provider-googleplay`).

## Integration

### 1. Configure Maven repositories in your Android application

Add only the vendor Maven repositories required by the flavors you build in your Android project's `settings.gradle`:

```groovy
dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
        maven { url "https://developer.huawei.com/repo/" }
        maven { url "https://developer.hihonor.com/repo" }
    }
}
```

### 2. Attach providers per Gradle flavor

Keep channel SDKs strictly isolated across `productFlavors` so each store APK contains only its own billing adapter:

```groovy
android {
    flavorDimensions += "store"
    productFlavors {
        huawei { dimension "store" }
        honor { dimension "store" }
        samsung { dimension "store" }
    }
}

dependencies {
    huaweiImplementation project(":provider-huawei-hms")
    honorImplementation project(":provider-honor-iap")

    // Samsung distributes the Galaxy Store IAP v6 SDK manually from Samsung Developers.
    // Place the official AAR in your app's libs/ directory (or link :IAP6Helper) alongside :provider-samsung-iap.
    samsungImplementation project(":provider-samsung-iap")
    samsungImplementation files("libs/samsung-iap-6.x.x.aar")
}
```

### 3. Optional C++ provider configuration

All providers are discovered automatically at runtime through `ServiceLoader`. When needed, pass explicit selection or provider initialization parameters through `InstallOptions`:

```cpp
#include <huxerui/huxerui.h>
#include <huxerui/inapppurchase.h>

using namespace huxerui;
using namespace huxerui::inapppurchase;

const Application application{
    App,
    {.application_hooks = {MakeInstallHook({
         .preferred_provider_id = std::string("huawei.hms"),
         .provider_config = {
             {"honor.appId", "YOUR_HONOR_APP_ID"},
             {"honor.cpId", "YOUR_HONOR_CP_ID"},
             {"samsung.mode", "production"},
         },
     })}},
};
```

Checkout resolution activities required by Huawei HMS IAP (`IntentSender`) and Honor IAP (`Intent`) are handled automatically through `Lib-InAppPurchase`'s transparent `InAppPurchaseActivityProxy` without modifying `MainActivity`.

## Provider notes

- **Huawei HMS IAP (`huawei.hms`)**: requires Huawei AppGallery Connect setup (`agconnect-services.json` and the AGConnect plugin in the host app). Consumables require explicit `FinishTransactionAsync()`; non-consumables and subscriptions are verified via `VerificationPayload::signed_data` (`inAppPurchaseData`) and `VerificationPayload::signature` (`inAppDataSignature`).
- **Honor IAP (`honor.iap`)**: configure Honor App ID and CP ID either in `AndroidManifest.xml` or through `InstallOptions::provider_config` (`honor.appId`, `honor.cpId`, optional `honor.sandbox = "true"`).
- **Samsung Galaxy Store IAP (`samsung.iap`)**: uses a compile-only API stub (`:samsung-iap-stub`, never packaged into the AAR) so this repository never redistributes Samsung's closed-source SDK binary. Supply the official Samsung IAP v6 AAR or `:IAP6Helper` module in your host application's `samsung` flavor. If omitted at runtime, `QueryCapabilitiesAsync()` reports `StoreAvailability::NotConfigured`.

## Running unit tests

```sh
./gradlew :provider-huawei-hms:testDebugUnitTest \
          :provider-honor-iap:testDebugUnitTest \
          :provider-samsung-iap:testDebugUnitTest
```

If `Lib-InAppPurchase` is checked out at a custom location, pass `-PhuxeruiInAppPurchaseAndroidDir=/path/to/Lib-InAppPurchase/platform/android`.

## License

Lib-InAppPurchase-Providers is distributed under the [MIT License](LICENSE).
