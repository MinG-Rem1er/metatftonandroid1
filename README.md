# TFT Meta Companion (Android)

Ứng dụng Android hiển thị đội hình meta TFT, thống kê trang bị cho tướng và lõi (augment), đồng bộ dữ liệu từ GitHub.

## Tính năng

- Danh sách đội hình theo tier, lối chơi, chỉ số Top 4 / win rate / avg place, bàn cờ 4 hàng x 7 ô.
- Hồ sơ trang bị theo tướng: BIS items, item linh hoạt, tổ hợp trang bị có số liệu.
- Danh mục tướng / tộc / trang bị / lõi theo bản vá mới nhất, tên tiếng Việt, kèm tên tiếng Anh.
- Đồng bộ `data/meta_data.json` từ GitHub; dữ liệu dự phòng trong `TFTMetaCompanion/data/`.
- Payload **schema v2** (vẫn giữ `teamComps` và `championItemProfiles` để tương thích phiên bản cũ).

## Build

```bash
# Có Gradle wrapper
./gradlew assembleDebug --no-daemon

# Không có wrapper (dùng Gradle cài sẵn)
gradle assembleDebug --no-daemon
```

APK đầu ra: `app/build/outputs/apk/debug/app-debug.apk`.
Có thể mở toàn bộ project bằng Android Studio rồi chạy **Run > Run 'app'**. Assets khởi động nằm tại `app/src/main/assets/meta_data_bootstrap.json` để app hiển thị dữ liệu ngay cả khi chưa có mạng.

## CI

- `.github/workflows/build-debug-apk.yml`: build APK trên push, PR và workflow_dispatch; upload artifact tên `TFTMetaCompanion-debug`.
- `.github/workflows/update-meta-data.yml`: chạy pipeline Python hàng ngày, validate JSON, copy sang `TFTMetaCompanion/data/`, chỉ commit khi có thay đổi.

Chạy pipeline locally:

```bash
python3 -m pip install requests
python3 backend/fetch_tft_meta.py
python3 -m json.tool data/meta_data.json > /dev/null
cp -f data/meta_data.json TFTMetaCompanion/data/meta_data.json
```

## Nguồn dữ liệu và nhãn heuristic

Pipeline (`backend/fetch_tft_meta.py`) lấy patch mới nhất từ Data Dragon `versions.json` (không hardcode). **Set mới nhất được tự phát hiện** (kiểm tra `setN` từ mới nhất về cũ trên Blitz TFT static JSON; hiện tại **Set 19 - Prismatic Tour**), không hardcode số set. Catalogue tướng/tộc/trang bị/lõi (tiếng Việt + tiếng Anh) lấy từ Blitz `setN/en_us` + `setN/vi_vn`; icon chính thức từ Riot Data Dragon `tft-champion.json`, `tft-trait.json`, `tft-item.json`; icon lõi từ CommunityDragon khi có. Trang bị ghép (`components`) và hạng lõi (Bạc/Vàng/Kim Cương từ tier1/2/3) lấy từ nguồn cộng đồng đã nêu.

Thứ tự ưu tiên số liệu:

1. **Riot API** - nếu đặt secret `RIOT_API_KEY` (tuỳ chọn; `RIOT_REGION` mặc định `vn2`, `RIOT_ROUTING` mặc định `sea`). Dùng trận đấu xếp hạng cao để tính tỉ lệ thật.
2. **META_STATS_URL** - endpoint JSON do bạn cấu hình; tự động bỏ qua khi 404/timeout/JSON sai. Giá trị `winRate`, `top4Rate`, `pickRate`, `avgPlace` thật (nếu có) sẽ ghi đè; `isHeuristic=false`.
3. **Catalog heuristic** - chỉ khi không có mẫu xếp hạng. Mọi entry heuristic đều có `isHeuristic: true`, `sampleSize: 0` và `winRate`, `pickRate`, `avgPlace` **bằng 0.0**; `source` và `sources` ghi rõ `heuristic (no ranked sample)`. Không bịa số liệu. `top4Rate` cũng để `0.0`; tier trong trường hợp này chỉ là gợi ý theo hạng lõi và có `tierBasis` ghi rõ heuristic. Đội hình được tổng hợp từ kích hoạt tộc/hệ thật trong game, không phải meta xếp hạng.

Trường `sampleSize` ở payload là số trận đấu đã dùng (0 khi không có mẫu). Mỗi comp/profile/augment cũng có `sampleSize` riêng.

### Thêm META_STATS_URL

Đặt secret repository `META_STATS_URL` trỏ tới endpoint trả về **JSON list** các bản ghi. Ví dụ:

```json
[
  {
    "championId": "TFT17_Ashe",
    "winRate": 17.9, "top4Rate": 56.4, "pickRate": 12.1,
    "avgPlace": 4.12, "games": 850,
    "bisItems": ["TFT_Item_InfinityEdge", "TFT_Item_GiantsSlayerGreatsword"],
    "flexItems": ["TFT_Item_LastWhisper"],
    "itemCombos": [
      {"items": ["TFT_Item_InfinityEdge", "TFT_Item_GiantsSlayerGreatsword"], "winRate": 19.2, "pickRate": 7.4, "games": 310}
    ]
  },
  {
    "augmentId": "TFT17_Augment_Something",
    "winRate": 18.5, "top4Rate": 57.0, "pickRate": 9.2, "avgPlace": 4.05, "games": 640
  },
  {
    "type": "comp",
    "name": "4 Bruiser - Jinx",
    "coreChampionIds": ["TFT17_Jinx", "TFT17_Vi"],
    "coreTraits": ["TFT17_Bruiser"],
    "winRate": 16.8, "top4Rate": 58.1, "pickRate": 8.3, "avgPlace": 3.92, "games": 420
  }
]
```

Chấp nhận alias: `championName`, `augment`, `traitIds`, `matches`/`gamesPlayed` thay cho `games`. Có thể bọc danh sách trong `{"records": [...]}`.

### Công thức tier augment

Khi có mẫu xếp hạng (tối thiểu 5 trận cho mỗi lõi), chuẩn hoá min-max từng chỉ số trong tập lõi có mẫu rồi tính:

```
score = 0.5 * normalizedWin + 0.3 * normalizedTop4 + 0.2 * normalizedPick
```

`normalizedWin = (win - minWin) / (maxWin - minWin)`, tương tự cho Top 4 và pick rate. Nếu chỉ có một lõi có mẫu (hoặc các giá trị bằng nhau), dùng mốc cố định đã clamp về `[0, 1]`: `win/25`, `(top4-40)/25`, `pick/15`.

`S >= 0.85`, `A >= 0.70`, `B >= 0.55`, `C >= 0.40`, còn lại `D`. Hạng lõi (silver/gold/prismatic) tự nhận diện từ `apiName`, icon hoặc tên; mặc định `gold`. Khi `sampleSize == 0`, dùng tier theo hạng (`silver=C`, `gold=B`, `prismatic=A`) và gắn `tierBasis: heuristic (rank default, no ranked sample)`.

## Overlay trong trận

- Bong bóng vàng kéo thả được, bắn vào mép màn hình; bảng điều khiển 3 tab: **Đội hình đã ghim**, **Gợi ý xoay bài**, **Cài đặt** (bật/tắt đọc Shop, đọc Lõi, quét ngay).
- `ScreenCaptureService` dùng `MediaProjection` + `ImageReader`, OCR ML Kit (Latin, hỗ trợ tiếng Việt) mỗi 1.8 giây; `ScreenRegionCalibrator` tính vùng cửa hàng/bàn cờ/lõi theo độ phân giải máy. Không gửi ảnh ra ngoài.
- `OverlayDrawView` vẽ khung phát sáng lên 5 ô cửa hàng (`FLAG_NOT_TOUCHABLE`, không cản chạm) và badge `S/A/B/C/D` kèm AVP/Win lên 3 thẻ lõi. Tự ẩn khi rời màn hình chọn lõi.
- Khi chưa có `RIOT_API_KEY`/`META_STATS_URL`, số liệu là heuristic (`sampleSize = 0`) nên UI hiện `—` thay vì `0.0%` và badge lõi hiện `?`.

## Quyền cần thiết

- Android: `INTERNET` + `ACCESS_NETWORK_STATE` để đồng bộ dữ liệu; `SYSTEM_ALERT_WINDOW` (overlay) nếu dùng tính năng hiển thị đội hình nổi; `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_MEDIA_PROJECTION` và `POST_NOTIFICATIONS` trên Android 13+ cho overlay chạy nền.
- GitHub Actions: `contents: write` cho job cập nhật dữ liệu; artifact upload cho job build.
- Không commit token vào repo: `RIOT_API_KEY` và `META_STATS_URL` chỉ được khai báo như GitHub Secrets.
