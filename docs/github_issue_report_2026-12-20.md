# Báo cáo GitHub Issue (2 tuần) — 06/12/2026 đến 20/12/2026

## Tổng quan (Executive Summary)
- **Tổng số issue có hoạt động:** 33 issues
- **Đang mở (OPEN):** 14 issues (13 mới mở trong 2 tuần + 1 issue cũ `#188` có bình luận xác nhận thêm)
- **Đã đóng (CLOSED):** 19 issues (6 mới mở & đóng trong 2 tuần + 13 issue cũ được dọn dẹp ngày 08/12 và 14/12)
- **Mới tạo trong 2 tuần:** 19 issues (13 đang mở, 6 đã đóng)

### Top 5 ưu tiên cao nhất
1. **`#249`** — Crash `LazyColumn` do trùng key khi xem component của Firefox (đã xác định rõ nguyên nhân trong code).
2. **`#188`** — Bootloop trên Realme P3 Ultra khi freeze default installer qua Shizuku (đã có người dùng thứ 2 xác nhận trên thiết bị thật).
3. **`#232`** — Bộ lọc "Disabled" hiển thị nhầm app sleeping / deep sleeping (đã xác định rõ nguyên nhân trong code).
4. **`#250` & follow-up `#242`** — Phản ứng mạnh từ người dùng FOSS về đồ họa AI mascot bắt buộc và việc bản mới tự chuyển scanner mặc định sang AppShield, ghi đè cả cấu hình VirusTotal API key hiện có.
5. **`#244`** — Cache tích tụ không tự xóa sau khi cài (đã có người dùng tạo fork riêng để xử lý).

---

## Chi tiết 14 Issue Đang Mở

### Nhóm P0/P1 — Crash, An toàn thiết bị & Lỗi chức năng

#### 1. [#249](https://github.com/pass-with-high-score/universal-installer/issues/249): 查看firefox的Activity导致崩溃 (Crash khi xem Activity/Components của Firefox)
- **Tác giả:** `@ling0z0` | **Ngày tạo:** 19/12/2026 | **Trạng thái:** OPEN (0 bình luận)
- **Mô tả:** Khi xem danh sách component của Firefox, app bị crash do trùng key trong `LazyColumn` (ví dụ `androidx.startup.InitializationProvider` xuất hiện trùng trong danh sách `ProviderInfo`).
- **Root cause (đã xác nhận trong code):**
  - `app/src/main/java/app/pwhs/universalinstaller/presentation/manage/inspector/InspectorComponentsTab.kt` (dòng 208) dùng `key = { "${it.type.name}|${it.className}" }`.
  - Cùng file (dòng 185) cũng dùng `key = { "${it.activityName}|${it.uriPattern}" }` cho danh sách Deep Links, có nguy cơ tương tự nếu trùng pattern.
- **Đề xuất khắc phục:** Deduplicate dữ liệu trong `AppInspectorLoader.kt` hoặc bổ sung `index`/authority vào `key` của `LazyColumn`.

#### 2. [#188](https://github.com/pass-with-high-score/universal-installer/issues/188): Bootloop on Realme P3 Ultra
- **Tác giả:** `@Sanjay-Ultra` | **Ngày tạo:** 02/11/2026 | **Cập nhật:** 11/12/2026 | **Trạng thái:** OPEN (1 bình luận)
- **Mô tả:** Người dùng đặt Universal Installer làm installer/uninstaller mặc định, freeze package installer mặc định của hệ thống và thu hồi quyền cài đặt của các app khác qua Shizuku → máy bị bootloop, phải format máy.
- **Diễn biến mới:** Ngày 11/12, `@ChipLG08` xác nhận gặp tình trạng tương tự trên điện thoại của mình.
- **Đề xuất khắc phục:** Bổ sung cảnh báo mức nguy hiểm cao hoặc chặn trực tiếp thao tác freeze stock package installer trong `DefaultUninstallerLogic.kt` / `InstallerBackendFactory.kt`.

#### 3. [#232](https://github.com/pass-with-high-score/universal-installer/issues/232): "Disabled" app filter is wrong
- **Tác giả:** `@AnonymousUser98` | **Ngày tạo:** 08/12/2026 | **Cập nhật:** 09/12/2026 | **Trạng thái:** OPEN (1 bình luận)
- **Mô tả:** Bộ lọc "Disabled" hiển thị cả các app ở trạng thái sleeping và deep sleeping, thay vì chỉ hiển thị app bị vô hiệu hóa. Maintainer đã xác nhận lỗi ngày 09/12.
- **Root cause (đã xác nhận trong code):**
  - `app/src/main/java/app/pwhs/universalinstaller/presentation/manage/util/ManageFilterHelper.kt` (dòng 166) chỉ kiểm tra `!app.enabled` (`ApplicationInfo.enabled`), nên trên Samsung One UI gom cả các app sleeping / deep sleeping (`COMPONENT_ENABLED_STATE_DISABLED_UNTIL_USED`).
- **Đề xuất khắc phục:** Kiểm tra `PackageManager.getApplicationEnabledSetting(pkg)` để tách biệt `DISABLED`/`DISABLED_USER` khỏi `DISABLED_UNTIL_USED`.

#### 4. [#236](https://github.com/pass-with-high-score/universal-installer/issues/236): [Bug] AppShield Deep Scan upload, scanning and showing the result take a very long time
- **Tác giả:** `@DarkHorse313` | **Ngày tạo:** 11/12/2026 | **Cập nhật:** 12/12/2026 | **Trạng thái:** OPEN (1 bình luận)
- **Mô tả:** Quét APK 25–50 MB bằng AppShield Deep Scan mất khoảng 5+ phút trên cả Wi-Fi lẫn dữ liệu di động (Samsung Galaxy F34 5G, app v2.1.0). Maintainer đã xin video quay lại tiến trình ngày 12/12, đang chờ người dùng phản hồi.
- **Gợi ý từ người dùng:**
  1. Kiểm tra file hash / kết quả cache trên server trước khi upload.
  2. Hiển thị rõ % upload, trạng thái quét và thời gian ước tính.
  3. Poll kết quả nhanh hơn để hiển thị ngay khi server hoàn tất.
  4. Cho phép quét chạy nền kèm notification.
  5. Hiện nút retry nếu bị treo quá lâu.

#### 5. [#240](https://github.com/pass-with-high-score/universal-installer/issues/240): Universal Installer update flagged as malware
- **Tác giả:** `@drewauff` | **Ngày tạo:** 13/12/2026 | **Cập nhật:** 14/12/2026 | **Trạng thái:** OPEN (1 bình luận)
- **Mô tả:** Bản cập nhật v2.2.1 bị phần mềm diệt virus báo nhầm là malware.
- **Trạng thái xử lý:** Maintainer đã gửi báo cáo false positive cho vendor ngày 14/12 và đang chờ phản hồi.

---

### Nhóm P2 — Cải tiến UX & Yêu cầu tính năng

#### 6. [#250](https://github.com/pass-with-high-score/universal-installer/issues/250): [Feature request] Option to disable/replace the mascot graphics
- **Tác giả:** `@gaussandhisgun` | **Ngày tạo:** 19/12/2026 | **Cập nhật:** 20/12/2026 | **Trạng thái:** OPEN (1 bình luận)
- **Mô tả:** Người dùng phản đối gay gắt việc bắt buộc hiển thị đồ họa AI mascot mỗi khi cài đặt app và yêu cầu tùy chọn tắt. Maintainer đã phản hồi ngày 20/12 (nhắc nhở góp ý lịch sự hơn và hứa sẽ cải thiện).
- **Đề xuất khắc phục:** Thêm công tắc trong Settings (ví dụ: *"Hiển thị hình minh họa mascot"*) để fallback về Material Icons tại các màn hình đang dùng mascot (`InstallScreen.kt`, `DialogInstallStages.kt`, `VirusScanProgressBottomSheet.kt`, v.v.).

#### 7. [#244](https://github.com/pass-with-high-score/universal-installer/issues/244): The cache accumulates without being deleted
- **Tác giả:** `@super585` | **Ngày tạo:** 14/12/2026 | **Cập nhật:** 19/12/2026 | **Trạng thái:** OPEN (2 bình luận)
- **Mô tả:** Đề nghị thêm tùy chọn tự động xóa cache sau khi cài xong hoặc thất bại, và cài APK trực tiếp từ bộ nhớ máy không sao chép vào cache.
- **Diễn biến mới:** Ngày 19/12, `@ling0z0` chia sẻ bản fork (`ling0z0/universal-installer-fork`) và tác giả xác nhận chạy tốt.
- **Đề xuất khắc phục:** Thêm tùy chọn tự động dọn cache sau khi cài đặt (thành công/thất bại) và tối ưu luồng đọc trực tiếp khi khả thi.

#### 8. [#245](https://github.com/pass-with-high-score/universal-installer/issues/245): Long version strings use up all available space
- **Tác giả:** `@HirschBerge` | **Ngày tạo:** 14/12/2026 | **Trạng thái:** OPEN (0 bình luận)
- **Mô tả:** Khi chuỗi version quá dài, hiển thị ngang (`old → new`) chiếm hết chiều rộng. Người dùng đề xuất phát hiện độ dài và chuyển sang mũi tên xuống (`↓`).

#### 9. [#243](https://github.com/pass-with-high-score/universal-installer/issues/243): [Feature request] Show the build number next to the version name during installation and update to compare versions
- **Tác giả:** `@super585` | **Ngày tạo:** 14/12/2026 | **Trạng thái:** OPEN (0 bình luận)
- **Mô tả:** Hiển thị `versionCode` (build number) cạnh `versionName` khi cài đặt/cập nhật để dễ so sánh phiên bản. Nên xử lý gộp cùng `#245` để không bị tràn giao diện.

#### 10. [#239](https://github.com/pass-with-high-score/universal-installer/issues/239): [Feature Request] Prompt to enable test-only toggle & rename release files
- **Tác giả:** `@HookCode` | **Ngày tạo:** 13/12/2026 | **Trạng thái:** OPEN (0 bình luận)
- **Mô tả:**
  1. Khi cài gói test/beta thất bại (`INSTALL_FAILED_TEST_ONLY`), hiển thị hộp thoại gợi ý bật tùy chọn cho phép cài gói test (`-t`) tương tự InstallerX-Revived.
  2. Đề xuất đặt tên file release theo định dạng `TênApp-PhiênBản`.

#### 11. [#230](https://github.com/pass-with-high-score/universal-installer/issues/230): Unlimited AppShield scans with Pro (how?)
- **Tác giả:** `@AKGamerTech` | **Ngày tạo:** 07/12/2026 | **Cập nhật:** 08/12/2026 | **Trạng thái:** OPEN (1 bình luận)
- **Mô tả:** Mô tả AppShield nhắc tới gói Pro nhưng người dùng không thấy chỗ mua trong bản không có Play Billing. Maintainer đã xác nhận ngày 08/12 sẽ bỏ dòng này.
- **Đề xuất:** Kiểm tra lại xem các commit `6b0bd8d5` / `6b49b636` đã gỡ triệt để chữ "Pro" khỏi mô tả AppShield trên flavor không có billing chưa; nếu rồi có thể đóng issue.

---

### Nhóm P3 — Hỏi đáp / Không phải lỗi app (có thể trả lời & đóng)

#### 12. [#247](https://github.com/pass-with-high-score/universal-installer/issues/247): [Bug]: Install failed - Subway Surf
- **Tác giả:** `@syathiralthaf89-del` | **Ngày tạo:** 17/12/2026 | **Cập nhật:** 18/12/2026 | **Trạng thái:** OPEN (1 bình luận)
- **Mô tả:** Thiết bị hết dung lượng bộ nhớ (`Penyimpanan tidak cukup`). Maintainer đã hướng dẫn dọn bộ nhớ ngày 18/12 → **sẵn sàng đóng**.

#### 13. [#248](https://github.com/pass-with-high-score/universal-installer/issues/248): Bypass modified APK blocks
- **Tác giả:** `@Bryancyriel7` | **Ngày tạo:** 18/12/2026 | **Trạng thái:** OPEN (0 bình luận)
- **Mô tả:** Hỏi về khả năng bypass Google Play Enforcement đối với APK đã chỉnh sửa. Cần trả lời làm rõ giới hạn hệ thống và đóng với nhãn `question`.

#### 14. [#233](https://github.com/pass-with-high-score/universal-installer/issues/233): Bypass skip wait verification
- **Tác giả:** `@Bryancyriel7` | **Ngày tạo:** 10/12/2026 | **Trạng thái:** OPEN (0 bình luận)
- **Mô tả:** Thảo luận về việc có nên thêm tính năng bypass sau đợt siết sideloading năm 2027 hay không. Cần trả lời ngắn gọn và đóng với nhãn `question`/`discussion`.

---

## Lưu ý quan trọng từ Issue Đã Đóng có Follow-up Mới: [#242](https://github.com/pass-with-high-score/universal-installer/issues/242)

- **Tiêu đề:** Debloat the app! | **Tác giả:** `@Lakunake` | **Đã đóng:** 14/12/2026
- **Đã xử lý:** Trong commit `6b0bd8d5`, app đã ẩn tab Stats mặc định trên bản `opensource` (GitHub/F-Droid), gỡ bỏ Community Update Radar và ẩn badge `PRO` trên các bản không có Play Billing.
- **Follow-up ngày 16/12/2026 từ `@bilemke` (sau bản v2.2.4) — 4 điểm cần lưu ý:**
  1. **Tắt hoàn toàn việc thu thập Stats:** Người dùng muốn có tùy chọn không thu thập/lưu trữ dữ liệu thống kê, chứ không chỉ ẩn tab Stats.
  2. **Tự động đổi scanner mặc định sang AppShield:** Bản mới mặc định dùng AppShield (giới hạn 3 lượt miễn phí/ngày) và bật "Automatic Backup Fallback", **ghi đè ngay cả trên thiết bị đã cấu hình sẵn VirusTotal API key**. Người dùng đề nghị cho bật/tắt độc lập từng scanner (không ép Primary/Secondary/Backup).
  3. **Mô tả "scan level" chưa rõ nghĩa:** Trong `Settings → Security`, mục *Security & Lockers* nhắc đến "scan level" nhưng không giải thích rõ ý nghĩa.
  4. **APKMirror Submissions:** Mong muốn có tùy chọn gửi APK giống ML Manager mà không bắt buộc Universal Installer theo dõi/kiểm tra trạng thái submission.

---

## Tổng hợp 19 Issue Đã Đóng (06/12 – 20/12/2026)

### 1. Báo lỗi cài đặt tự động từ trong app (12 issues — không phải lỗi app)

| Nhóm nguyên nhân | Số lượng | Danh sách issue |
| :--- | :---: | :--- |
| FRP / Khóa bảo mật thiết bị | 3 | `#234` (RuStore), `#209` (BlockAds), `#201` (Horizon Android) |
| APK hỏng / chưa ký | 3 | `#235` (kasir-kantin), `#231` (TikTok), `#217` (Termux) |
| Xung đột chữ ký gói | 2 | `#237` (WhatsApp), `#219` (Propaganda Sanitation) |
| Sai kiến trúc CPU / thiếu thư viện hệ thống / thiếu split | 3 | `#238` (DSH Mobile), `#216` (Contacts thiếu `micloud-sdk`), `#215` (Groww thiếu split) |
| Hành vi đúng theo thiết kế | 1 | `#198` (Cài vào Work profile cần bật Shizuku/Root) |

### 2. Dọn dẹp issue cũ / đã giải quyết / spam ngày 08/12 (6 issues)

| Issue | Tiêu đề | Lý do đóng |
| :--- | :--- | :--- |
| `#199` | Google ai ultra | Spam / nội dung rỗng |
| `#165` | Add Installer Profile chooser to single install | Stale (>2 tháng không hoạt động) |
| `#118` | Backup enhancement | Stale (~3 tháng; Backup/Restore & Cloud Sync đã cập nhật lớn) |
| `#104` | Compatibility notification & theme deformation on Xiaomi | Đã sửa trong commit `d92ba4d` (>3 tháng không có báo cáo mới) |
| `#95` | More Options | Stale (>3 tháng; đa số install flags Shizuku/Root đã có) |
| `#59` | More native virustotal check for installed apps | Đã có AppShield / VirusTotal và Exodus tracker detection |

### 3. Góp ý sản phẩm đã xử lý (1 issue)

| Issue | Tiêu đề | Ghi chú |
| :--- | :--- | :--- |
| `#242` | Debloat the app! | Đã xử lý qua commit `6b0bd8d5`, xem thêm follow-up ngày 16/12 ở mục trên |

---

## Xu hướng nổi bật & Kế hoạch hành động (Action Plan)

### Bảng Action Plan

| Ưu tiên | Issue | Hành động cụ thể | Phạm vi |
| :---: | :--- | :--- | :--- |
| **P0** | **`#249`** | Sửa trùng key `LazyColumn` cho Providers/Deep Links (dedup hoặc thêm index/authority vào key) | `InspectorComponentsTab.kt`, `AppInspectorLoader.kt` |
| **P1** | **`#188`** | Thêm cảnh báo nguy hiểm / chặn freeze stock package installer | `DefaultUninstallerLogic.kt`, `InstallerBackendFactory.kt` |
| **P1** | **`#232`** | Dùng `getApplicationEnabledSetting` để loại trừ app sleeping/deep sleeping khỏi bộ lọc Disabled | `ManageFilterHelper.kt` |
| **P1** | **`#242` (follow-up)** | Không ghi đè scanner sang AppShield khi user đã có VirusTotal API key; xem xét toggle tắt thu thập Stats | Scanner settings / migration, Stats |
| **P2** | **`#250`** | Thêm tùy chọn tắt đồ họa mascot trong Settings (fallback về Material Icons) | Settings + các màn hình hiển thị mascot |
| **P2** | **`#244`** | Thêm tùy chọn tự xóa cache sau khi cài đặt (thành công/thất bại) | Install cache cleanup |
| **P2** | **`#245` + `#243`** | Hiển thị `versionCode` cạnh `versionName` và tự chuyển sang mũi tên xuống khi chuỗi dài | Install/Update version comparison UI |
| **P2** | **`#239`** | Gợi ý bật `-t` khi gặp `INSTALL_FAILED_TEST_ONLY`; cân nhắc quy ước đặt tên file release | Error dialog / CI release workflow |
| **P2** | **`#230`** | Xác minh commit `6b0bd8d5` / `6b49b636` đã xóa chữ "Pro" trên bản không billing rồi đóng | AppShield strings / triage |
| **P2** | **`#236` & `#240`** | Theo dõi video phản hồi từ `@DarkHorse313` và kết quả false-positive report từ vendor | Chờ bên ngoài |
| **P3** | **`#247`, `#248`, `#233`** | Đóng `#247` (đã trả lời); trả lời giới hạn hệ thống và đóng `#248`, `#233` | Triage GitHub |

### 2 nhận định chiến lược
1. **Giảm nhiễu từ nút "Report Issue" trong app:** Có **13/33 issues (39%)** trong 2 tuần qua là báo lỗi tự động cho các lỗi hệ thống hoặc lỗi file rõ ràng (đầy bộ nhớ `#247`, FRP, xung đột chữ ký, APK hỏng, sai ABI). Nên ẩn nút "Report on GitHub" hoặc đổi sang hướng dẫn khắc phục trực tiếp cho nhóm mã lỗi không phải bug của app.
2. **Giữ trải nghiệm gọn gàng cho cộng đồng FOSS (`opensource`):** Nên sớm bổ sung công tắc tắt mascot (`#250`), tôn trọng cấu hình VirusTotal API key hiện có của người dùng (`#242`), và rà soát triệt để mọi chỗ còn nhắc đến gói Pro trên bản không có Play Billing (`#230`).
