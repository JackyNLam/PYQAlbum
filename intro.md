# pyqAlbum 專案速覽

> 由 README.md 整理，供下一次快速掌握這個專案。細節以 README 與程式碼為準。

## 是什麼

- **Android 相簿管理 App**（Kotlin + Jetpack Compose），從 MediaStore 讀取本機照片與影片。
- 用 **DashScope（阿里雲百煉）AI** 對照片評分（1–100，`qwen3.8-omni-flash` 多模態模型），也用 `qwen-image-2.0` 做 AI 改圖。
- App 名稱：pyqAlbum（朋友圈相冊）。

## 技術與專案結構

- Kotlin 2.0.21、AGP 8.7.0、JDK 17、Compose BOM 2024.10.01、Navigation Compose 2.8.2
- Room 2.6.1（本機資料庫）、Coil 3.0.4（含 `coil-gif`、`coil-video`）
- OkHttp 4.12.0（AI 呼叫）、Security Crypto（加密存 API Key）、Gson
- WorkManager（背景 AI 評分）、ML Kit（離線 OCR，內建中英文模型）、ZXing core（離線 QR）
- 主要程式碼位於 `app/src/main/java/com/pyqcr/`：
  - `PyqCrApp.kt`：Application + Coil ImageLoaderFactory
  - `MainActivity.kt`：單一 Activity、edge-to-edge
  - `ai/`：`AiEditService`、`AiRatingService`、`AiEditSelectionStore`、`ImageResizer`
  - `data/`：`db/`（Room entities/DAO）、`model/`、`repository/`（MediaStore 掃描 + Room flow）
  - `ui/`：`component/`、`navigation/`（AppNavGraph）、`screen/`、`theme/`、`viewmodel/`（AlbumViewModel）
  - `util/`：ImageUtil、ImageEditEngine、BatchProcessor、PermissionHelper、MotionPhotoExtractor
- CI：`.github/workflows/android-ci.yml`，push 到 `main` 自動建置並上傳 APK
- 建置：`./gradlew assembleDebug`；輸出 `app/build/outputs/apk/debug/app-debug.apk`

## 導覽（左側抽屜 + 主要路由）

左側抽屜：**Library（Folder / Album View / Tag / Search）、Tools（Image Edit / WeChat Grid）、AI（AI Edit / AI Rating / AI Tag）、Private（Photo Vault / Recycle Bin）、Settings（Action Menu）**（沒有 All-files 開關，權限只在照片權限後詢問一次）。

| Route / Screen | 用途 |
|---|---|
| `album` / AlbumScreen | 主瀏覽：資料夾格 → 媒體格（圖片＋影片，Grid/Waterfall/Justified） |
| `tag` / TagScreen | 標籤列表 → 各標籤的照片（含 Favourite 偽標籤） |
| `rating` / RatingScreen | 依使用者評分 / AI 分數排序篩選 |
| `image_detail/{uri}` | 全螢幕檢視器：下滑返回、上滑浮動動作列、左右切換、縮放平移 |
| `ai_edit` / AiEditScreen | AI 改圖（qwen-image-2.0，來源圖＋區域選取＋參考圖＋prompt，10 個儲存槽） |
| `image_edit` / ImageEditScreen | 非 AI 編輯：裁切、縮放、任意角度旋轉、畫筆/馬賽克、文字、多圖層＋Reveal 筆刷 |
| `ai_rating` / AiRatingScreen | AI 評分配置、選取佇列、前景/背景執行、進度與 debug log |
| `search` / SearchScreen | 全庫搜尋：檔名、資料夾、日期區間、大小、星等、AI 分數、標籤多選（按 Search 才套用，表單與結果分頁） |
| `ai_select` / AiSelectScreen | 過渡頁，自動轉到 AiRatingScreen |
| `batch_edit/{mode}` / BatchEditScreen | 批次標籤 / 評分 / 縮放 |
| `vault` / VaultScreen | 密碼門禁的私人保險箱（AES-256-GCM 加密） |
| `PickImageActivity` | 對外開放 `ACTION_GET_CONTENT` / `ACTION_PICK`，讓其他 App 從 pyqAlbum 選圖 |

## 核心功能

### 瀏覽與檢視
- **三種版面**：Grid（3 欄方形）、Waterfall（3 欄瀑布流）、Justified（每列 3 張、固定 120dp 高）。
- **資料夾模式**：兩欄資料夾卡片（圖片＋影片合計數量），可依修改日期/數量/名稱排序；進入資料夾後媒體格可排序與 **Group by**（Day/Month/Year/Rating/AI Score），長按分組標頭可整組多選。
- **Album View 自訂順序**：相簿清單可切到「Custom order (drag)」，長按卡片左上角拖曳把手即可拖曳排序；拖曳時依手指所在的格位即時重排（卡片放大、抬升並讓位），放開後用單一 Room transaction 寫入順序，重新開啟 App 後仍保留。其餘建立時間、名稱、項目數、最後修改時間排序選項亦保留。
- **全螢幕檢視器**：無頂欄；下滑返回、上滑顯示浮動動作列（Info / Tags / AI Rating / AI Edit / Favourite / Resize / Rename / Text / Read QR / WeChat Grid / Copy / Move / Vault / Delete）；左右滑依目前顯示順序切換；縮放最高 30x（原生解析度）、平移 1:1 並限制邊界。
- **所有媒體皆可縮放**：主檢視器、Photo Vault、回收桶共用 `ui/component/MediaZoomGesture.kt` 的 `mediaZoomGestures`，在 Initial pointer pass 攔截雙指縮放與放大後平移，因此影片、GIF、動態照片等內含播放器/AndroidView 的媒體不會再吃掉手勢；雙擊切換 1x/3x 同樣生效。縮放與平移狀態以媒體 URI/id 為 key，切換媒體時重置。影片中央左右滑快轉會避開雙指手勢。
- **大圖 zoom 過渡**：所有媒體（資料夾格、相簿、自訂相簿、Search、Tag、Rating、回收桶、Photo Vault）點開大圖時，畫面由縮圖位置放大到全螢幕；下滑或按返回離開大圖時，畫面縮小回原縮圖位置後才關閉（縮圖座標記錄於 `MediaTransition.kt` 的 `MediaThumbnailBounds`）。檢視器全程使用不透明純黑背景（Scaffold containerColor 也是黑色），離開時不再淡出背景，避免返回上一層時閃白。
- **影片/GIF/動態照片**：影片顯示實際解碼幀並可播放（播放/暫停、拖曳進度、±10 秒、截圖）；GIF/動態 WebP 自動播放且有相同控制列；Motion Photo 可抽播放內嵌影片。
- 狀態還原：還原所在資料夾與滾動位置、縮放取景；返回時錨點維持同一張縮圖。
- 未評分/AI 徽章：使用者評分金色數字、AI 選取 ✨ 徽章、♥ 最愛徽章。
- **Search**：AND 條件、按下 Search 才查詢；支援**多選標籤篩選**（FilterChip 列，AND：符合所有選中標籤）；結果清單可長按多選，沿用 `BatchMultiSelectBar` 批次動作；點開檢視器照結果順序滑動；從檢視器下滑返回時會回到開啟圖片前的同一筆搜尋結果位置（螢幕 ON_PAUSE 時記錄首個可見項目與像素偏移，結果重新載入後以 `scrollToItem` 還原，搜尋條件也以 `rememberSaveable` 保留）；涵蓋圖片與影片（影片無評分/AI 分數）。

### AI 功能
- **AI Rating**：保存 API Key（EncryptedSharedPreferences）與模型名稱；選取佇列持久化。可用 **Run AI Rating**（WorkManager 背景，離開畫面仍跑，URI 清單用 cache file 繞過 10 KiB 限制）或 **Submit to AI Rating**（前景執行，OkHttp 可中斷）。有確定進度條 X/Y、狀態列、停止按鈕、debug log（HTTP 回應、重試等）。縮圖前會縮到 800px 並快取，且有 OOM-safe 降級（最後送原圖）。
- **AI Edit**：來源圖＋區域選取（Rectangle / Brush，多筆累積、Undo/Clear/橡皮擦、縮放平移、persist per URI）；可加第二、第三張參考圖；10 槽 prompt 庫；流程為 EXIF 校正 → 裁切 → 縮放（512–2048、16 的倍數）→ 呼叫 API → 結果縮回選取區原尺寸再貼回原圖；另存 `<base>.jpg` / `_input.jpg` / `_result.jpg` 供除錯；完整 debug log（可選取複製）。
- **Image Edit**：只編輯選取的照片池（可 Clear、移除單張，已刪照片自動剔除）；裁切、Resize（含 Pad to square）、任意角度旋轉、8 色畫筆、5 色半透明熒光筆、馬賽克、文字（3 種大小 6 色）、多圖層＋Reveal 筆刷、Undo、Save（輸出 `Pictures/PYQAlbum`）。
- **WeChat Grid**：原生移植 WechatGrid web 工具。用持久 pool（`WechatGridSelectionStore`）選 1 張中心圖＋18–90 張隱藏圖，產生 `moment-01..09.jpg`（同一中心格、底圖不同）；可調 tile 寬高、直幅保持或旋轉 90°；輸出到 `Pictures/PYQAlbum/WechatGrid`，可一鍵分享到微信。

### 整理與檔案操作
- **多選**：長按進入，可拖曳掃選並自動捲動；底部列有 ⋮ 選單（Select All / Deselect All / Tag / Rate / Favourite / AI & Tools › / Resize & Collage › / Organize › / Delete）。選單與全螢幕檢視器上滑動作列共用同一份可由 **Settings → Action Menu** 自訂的配置：可將任意動作加入 Top level（數量不限）、在 Top level 之間用上下箭頭排序，也可把動作分配到 AI / Tools / Organize 子選單並調整各子選單內順序（設定頁內建 Reset to default）。每個 level（含自訂 level）可挑選自己的圖示（16 個候選），儲存在設定中並顯示於動作列。
- **Album View**：相簿內選單提供 Change cover / **Copy to** / Move to / Rename album / Delete album（Action Menu 設定已移到左側抽屜最下方的 Settings 區塊）。
- **Tag / Rating**：Room 儲存，標籤名稱 UNIQUE，批次新增重用既有標籤；MediaStore 刷新保留既有評分與 AI 分數。評分列右側在已有星等時顯示「Clear」清除鈕（✕ 圖示＋文字），可直接歸零；唯讀顯示模式不顯示該鈕。
- **Rename**：透過 MediaStore 改名，content URI 不變，標籤/評分/最愛保留。
- **Copy / Move**：目的地先用 App 內資料夾選擇器（資料夾卡片），可切 All folders 檔案瀏覽器或 System SAF。Copy 依 MediaStore → 直接檔案 → SAF 順序寫入。Move 優先 in-place 更新 `RELATIVE_PATH`（同一 row、URI 與 metadata 保留）；不行才 probe → 複製 → 驗證大小 → 無對話框刪原件，刪不掉就保留並回報。舊的 `renameTo` 路徑已移除。
- **Delete**：Android 11+ 先移入系統回收站（直接寫 `IS_TRASHED=1`，不彈確認框），再處理非自有檔案；必要時一次性導向 All files access，且**絕不開 SAF 資料夾選擇器**。嘗試多種 provider URI 形式；輪詢 `awaitTrashedRows` 等待 trash flag 生效；`survivingUris` 驗證後用單一 toast 誠實回報 `x/y`；失敗顯示詳細診斷對話框並寫 logcat（`FileOpHelper`）。
- **Recycle Bin**：保留原資料夾結構；每資料夾可批次 Restore / Delete permanently；處理多 volume、trash URI、untrash 失敗回滾、consent dialog 結果驗證；全螢幕檢視器支援縮放、上滑動作面板、左右切換、影片播放。
- **Collage**：≥2 張，選背景色、欄數 2–5、順序，輸出並自動加上唯一 `Collage <timestamp>` 標籤，輸入原圖與拼圖輸出都會被標記（Folder View 與 Album View 皆同；Album View 經 `SearchBatchActions` 的 `autoTagCollage` 共用流程並寫入 Room `ImageEntity`）。**在 Album View 產生的拼圖會自動加入目前開啟的相簿**（`sourceAlbumId`，透過 `AlbumStore.addToAlbum` 寫入 `album_items`），完成訊息會同時標明已加入相簿。
- **Resize**（批次/單張）：500/1000/2000/自訂寬、可選 Pad to square + 背景色。
- **Favourite**：寫 MediaStore `IS_FAVORITE`（Android 13+ 優先用 `createFavoriteRequest`，11/12 直接寫入並驗證）；同步鏡像到 `Pictures/PYQAlbum/Favourites/` 讓微信等只認檔案的 picker 看得到；啟動時冪等清理/補齊，禁止重複鏡像。系統相簿設定的最愛也會在回前景時重讀。
- **All files access**：照片權限後詢問一次 `MANAGE_EXTERNAL_STORAGE`，用於全機資料夾瀏覽/複製/移動/匯出；HONOR 平行空間等拒寫目錄時自動申請一個頂層 SAF tree grant 並持久記住（`SafGrantStore`），之後同樹寫入不再詢問。
- **輸出可見性**：所有建立圖片經 MediaStore 寫入 `Pictures/PYQAlbum/`（`IS_PENDING` 清除後再 `MediaScannerConnection`）；預設目的地 `Pictures/PYQAlbum/`。
- **OCR / Read QR**：Text 用 ML Kit 離線中英文辨識（不可用於影片）；QR 用 ZXing core 離線解碼（保險箱內需先解密，無批次 QR）。
- **通知樣式**：全 App 的 snackbar 走 `AppSnackbarHost`，採淺色表面卡片、28dp 圓角、前面帶 launcher icon、單行收合基準，不用 Material 預設深色 `inverseSurface`。

### Photo Vault（保險箱）
- 存在 app 私有目錄 `externalFilesDir/vault`，其他相簿看不到。
- **兩組密鑰**：保險箱密碼（可修改，會重新加密所有項目）；另一把獨立「儲存加密金鑰」（只存 SHA-256 hash 作 AES key material，無法查看只能替換，解密時必須手動輸入）。
- 保留來源資料夾結構；可從相簿全螢幕選圖匯入（含影片），匯入後不自動加密。
- **Encrypt**：AES-256-GCM，每檔隨機 salt + PBKDF2 + `PYQVAULT1` header，明文刪除；加密項目顯示 🔒，未解密不能檢視或移出。
- **Decrypt**：輸入儲存金鑰，逐檔長度驗證後原子 temp-file 交換，金鑰錯誤則全不動。
- **Move out**：回到原資料夾（標準媒體目錄）否則 `Pictures/PYQAlbum`，逐位元組驗證後才移除保險箱副本。移出目的選擇畫面上方有可自動換行的 **Original path** 資訊面板（完整顯示長路徑，不再被卡片截斷），並標明實際會還原到的資料夾 **Restore original folder(s)**；若原資料夾不是標準媒體目錄而會改放到 `Pictures/PYQAlbum`，會以醒目提示說明。檢視器動作面板也顯示完整 **Original path** 與實際還原位置；格仔只顯示精簡路徑。移出完成的 Toast 會附上實際目的地。
- 批次列與資料夾視圖同款單列列；檢視器支援 30x 縮放（含影片/GIF）、左右瀏覽、上滑動作、下滑關閉、影片播放、Read QR。
- **Vault 內部資料夾移動**：可從資料夾內多選或全螢幕檢視器動作列，把項目移到保險箱內的其他既有資料夾，也可輸入名稱建立新資料夾；只更新保險箱分類 metadata，不改動加密內容或媒體 bytes。匯入時的資料夾另存於 `importedFolder`，被 vault 內移動過的項目在格仔顯示 `↪` 標記、檢視器與移出畫面會提醒「已於 vault 內移動，移出仍沿用匯入時原路徑」，避免誤認 recovery path。

### 對外 Picker（PickImageActivity）
- 註冊 `ACTION_GET_CONTENT`（`image/*`）與 `ACTION_PICK`；開啟資料夾視圖，分 **Folders / Tags（含 Favourites）/ All photos** 分頁；支援 caller 的 `EXTRA_ALLOW_MULTIPLE` 跨資料夾/標籤多選，回傳 content URIs 與讀取授權（`data`、`ClipData`、`EXTRA_STREAM`）。

### 權限與返回行為
- 系統 Back 逐層退：drawer → 保險箱全螢幕檢視 → 回收站資料夾 → 多選 → 資料夾/標籤下鑽 → 回資料夾瀏覽。
- All files access 只在照片權限取得後要求一次，無抽屜開關；`pyqcr_permissions` 記錄 `asked_all_files_access`。

## 尚未完成 / 注意事項（README 列出的 Outstanding Items）

1. pHash 重複偵測尚未整合進 AiRatingService
2. App icon：`R.mipmap.ic_launcher` 缺失（程式碼目前透過 PackageManager 取 launcher icon）
3. 批次縮放的外部儲存寫入權限需完整 SAF 處理
4. Gradle wrapper JAR 本地缺失（GitHub Actions 會自動產生）
5. TagScreen 圖片載入 LaunchedEffect 順序問題
6. 尚無單元測試 / UI 測試
7. `BottomActionBar.kt` 已不再使用（被 inline 的 `BatchMultiSelectBar` 取代）
