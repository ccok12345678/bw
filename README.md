# BW

Android 10 以上的離線黑白相機。使用 Kotlin、Jetpack Compose、CameraX、DataStore 和 OpenGL ES 3.0。

## 使用方式

- 首次啟動可授權使用相機。以左下角的相簿按鈕匯入照片時不需要相機權限。
- 拍攝與編輯畫面的面板預設收起。點箭頭或在取景畫面上滑即可展開。再次點箭頭、下滑或按返回鍵即可收起。
- 在「相機 → 語言」選擇跟隨系統、English 或繁體中文。切換語言時保留濾鏡設定。
- 左右滑動取景畫面切換濾鏡，點擊對焦，雙指縮放。點倍率可切換 1× 和 2×，實際倍率依鏡頭支援範圍而定。
- 在「調整」選擇參數並拖曳滑桿。雙擊參數名稱或點數值可歸零。選擇另一個濾鏡會套用該濾鏡的完整設定，可先到「濾鏡 → 儲存濾鏡」保留目前調整。可儲存八款自訂濾鏡。
- 相機支援 4:3、1:1 和 16:9，提供格線、閃光燈及 3 秒或 10 秒倒數。點倒數畫面可取消拍攝。
- 拍攝後立即預覽黑白照片，同時自動將 JPEG 存入相簿的 Pictures/BW。儲存完成後可分享成品，或用原始影像繼續編輯。
- 點照片、相機圖示或按返回鍵即可回到取景畫面，已開始的儲存會繼續進行。關閉預覽後仍可從相簿匯入已儲存的黑白照片。
- 在編輯畫面的「裁切」頁籤可選擇比例、旋轉、雙指縮放和拖曳構圖。按勾號會另存黑白副本，保留來源照片。

## 建置

準備 JDK 17、Android SDK Platform 35、Build Tools 35.0.0，設定 ANDROID_HOME 或在 local.properties 指定 sdk.dir。首次建置需要網路、curl 及 sha256sum 或 shasum。專案的 gradlew 會先下載並核對 Gradle Wrapper JAR，再由 Wrapper 核對 Gradle 8.11.1。校驗值取自 [Gradle 官方清單](https://gradle.org/release-checksums/)。

```sh
./gradlew testDebugUnitTest assembleDebug
./gradlew connectedDebugAndroidTest
```

APK 位於 `app/build/outputs/apk/debug/app-debug.apk`。第二個指令需連接支援 OpenGL ES 3.0 的 Android 10 以上裝置或模擬器。裝置測試涵蓋拍攝後預覽、儲存中關閉預覽、儲存失敗後編輯、語言切換、面板收合、旋轉、鏡像、跨區塊銳化與灰階輸出。

Linux 主機可另外執行 `./tests/check.sh`。需安裝 Python 3、C++17 編譯器、glslangValidator、Mesa EGL 和 GLES 開發檔。此測試會直接編譯並渲染應用程式的 GLSL，檢查六款濾鏡、九項調整、預覽與輸出方向及分塊一致性，也會比對兩種語言的資源。它不會執行 Android 或 Kotlin。

## 實作與限制

- CameraX 的 ImageAnalysis 將 RGBA 畫面交給 GLSurfaceView。ImageCapture 在記憶體取得照片，與匯入照片共用 `mono.frag`。只有經過黑白處理的成品會寫入 MediaStore。
- 曝光是軟體亮度調整，範圍為 ±3 EV。它不控制感光元件的曝光時間。預覽與輸出解析度有別，銳化及細節可能略有差異。
- 匯入照片按記憶體預算縮放，上限為 2,400 萬像素。編輯預覽最長邊為 2,048 像素。匯出使用來源解析度裁切，以 1,024 像素分塊並保留一圈鄰接像素。
- 實機驗收應涵蓋前後鏡頭、橫直拍、拒絕權限後匯入、相簿儲存與分享，以及不同手機上的幀率與切換延遲。
