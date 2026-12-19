# Third-party notices

## WeChat-LiquidGlass (mmliquidglass)

- Source: https://github.com/liuran001/WeChat-LiquidGlass
- Author: liuran001
- License: MIT (full text in [THIRD_PARTY_LICENSES/mmliquidglass-LICENSE.txt](THIRD_PARTY_LICENSES/mmliquidglass-LICENSE.txt))
- Usage in HyperGlass: the original compiled DEX is bundled unchanged as `vendor/mmliquidglass.dex` and packaged as `classes2.dex`. The `LiquidGlassModule` entry is loaded for WeChat (`com.tencent.mm`) and QQ (`com.tencent.mobileqq`), preserving its original liquid-glass tab bar implementation and interactions.

No modifications were made to the bundled WeChat-LiquidGlass classes.
