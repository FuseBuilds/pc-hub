# Other people's work in PC Hub

| Part | Version | Used for | Licence |
| --- | --- | --- | --- |
| [FreeRDP and WinPR](https://github.com/FreeRDP/FreeRDP) | 3.35.1 | The Remote Desktop engine | [Apache 2.0](freerdp-Apache-2.0.txt) |
| [OpenSSL](https://github.com/openssl/openssl) | 4.0.1 | Encryption | [Apache 2.0](openssl.txt) |
| [OpenH264](https://github.com/cisco/openh264) | 2.6.0 | Video | [BSD 2-clause](openh264.txt) |
| [Opus](https://github.com/xiph/opus) | 1.5.2 | Audio | [BSD 3-clause](opus.txt) |
| [libjpeg-turbo](https://github.com/libjpeg-turbo/libjpeg-turbo) | 3.1.4.1 | Pictures | [BSD-style](libjpeg-turbo.txt) and [IJG](libjpeg-ijg.txt) |
| [libpng](https://github.com/pnggroup/libpng) | 1.6.58 | Pictures | [libpng](libpng.txt) |
| [libwebp](https://github.com/webmproject/libwebp) | 1.6.0 | Pictures | [BSD 3-clause](libwebp.txt), with a [patent grant](libwebp-patents.txt) |
| [cJSON](https://github.com/DaveGamble/cJSON) | 1.7.19 | Reading data | [MIT](cjson.txt) |
| [uriparser](https://github.com/uriparser/uriparser) | 1.0.2 | Reading links | [BSD 3-clause](uriparser.txt) |
| [JSch](https://github.com/mwiede/jsch) | 2.28.10 | SSH, for shutting down | [BSD-style](jsch.txt), with [JZlib](jsch-jzlib.txt) and [jBCrypt](jsch-jbcrypt.txt) |
| [Outfit](https://github.com/Outfitio/Outfit-Fonts) | | The font | [OFL 1.1](outfit-OFL.txt) |

The engine's files in `app/src/main/jniLibs` were built from FreeRDP's official source by [this workflow](../.github/workflows/freerdp-trial.yml). `LibFreeRDP.java` is our own, but keeps FreeRDP's class and method names because the engine looks for them.

This software is based in part on the work of the Independent JPEG Group.

H.264 video is covered by patents. The licences above cover the code, not those patents, so look into that before handing out built copies of the app.
