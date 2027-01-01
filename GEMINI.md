# Project Instructions

## Workflows & Rules
- **Build Verification:** Bắt buộc build test xong (`./gradlew assembleDebug`) mới được báo "done" hoặc xác nhận hoàn thành tác vụ. Đảm bảo project compile thành công và không có lỗi hồi quy.
- **Auto-Install on Connected Device:** Sau khi sửa code và build thành công (`./gradlew assembleDebug`), **tự động** kiểm tra `radb devices` và cài bản debug của module vừa sửa lên thiết bị tương ứng đang kết nối bằng `radb` (không hỏi lại user; quy tắc này ưu tiên hơn *Explicit Instruction Only*):
  - `:app` (hoặc `:core` / `:updater` ảnh hưởng phone) → cài `app/build/outputs/apk/play/debug/app-play-debug.apk` lên điện thoại (mở app sau khi cài).
  - `:tv` → cài APK debug TV lên thiết bị Android TV đang kết nối.
  - `:wearos` → cài APK debug Wear OS lên đồng hồ/emulator Wear OS đang kết nối.
  - Nếu gặp `INSTALL_FAILED_UPDATE_INCOMPATIBLE` (khác chữ ký), tự gỡ bản cũ rồi cài lại.
  - Nếu không có thiết bị phù hợp đang kết nối (`radb devices` trống hoặc không khớp form factor), bỏ qua bước cài và báo ngắn gọn.
  - Bỏ qua bước tự cài nếu tác vụ chỉ là câu hỏi, tài liệu, git/issue, hoặc thay đổi không đụng code Android.
- **File Size & Reusability:** No source code file should exceed 500 lines. Proactively split files into logical components. Always prefer reusing or updating existing logic over writing new redundant code.
- **Temporary Scripts Cleanup:** Nếu tạo file Python hoặc script tạm để code/parse data, bắt buộc phải xóa nó đi sau khi dùng xong để tránh rác project.
- **Explicit Instruction Only:** Đảm bảo không tự ý làm hoặc thay đổi các logic không liên quan khi chưa nhận được yêu cầu rõ ràng từ user.
- **Safe Modifications:** Luôn kiểm tra kỹ diff change (so sánh thay đổi) trước và sau khi sửa file để đảm bảo không xóa mất code đang có của user.
- **Pre-Release CI & Fastlane Verification:** Trước khi release/bump version mới:
  - Bắt buộc kiểm tra tính đồng bộ giữa `fastlane/Fastfile` và `.github/workflows/publish-release.yml` (tasks build của các module thay đổi như `:app:bundlePlayRelease`, `:tv:bundlePlayRelease`, `:wearos:bundleRelease`, đường dẫn artifact output).
  - Bắt buộc chạy build test các task release của module có thay đổi (kèm `./gradlew assembleDebug`) trước khi push tag để đảm bảo GitHub Actions hoàn toàn không bị fail.
  - Changelog release trên GitHub: Bắt buộc tổng hợp tất cả các form factor có thay đổi trong đợt release đó (Phone, Android TV, Wear OS). Form factor nào có thay đổi thì bắt buộc phải có mục release note riêng (`### 📱 Phone (App)`, `### 📺 Android TV`, `### ⌚ Wear OS`).

## AI Guidance & Custom Skills
This project uses specialized Gemini CLI skills to automate complex tasks. When you encounter the following scenarios, you SHOULD activate and follow the corresponding skill:

- **Implementing New Features:** Use the `cook` skill. It provides a structured "kitchen" workflow (Research -> Recipe -> Cook -> Taste Test).
  - Location: `.agents/skills/cook/SKILL.md`
- **Releasing New Versions:** Use the `upgrade-app` skill. It automates version bumping, changelog generation, tagging, and GitHub releases.
  - Location: `.agents/skills/upgrade-app/SKILL.md`
- **Translating CSV Files:** Use the `csv-translator` skill. It handles splitting large files, translation, and auto-importing strings into Android resources.
  - Location: `.agents/skills/csv-translator/SKILL.md`

Always refer to the project-specific memory in `.gemini/tmp/universal-installer/memory/MEMORY.md` for private local context.
