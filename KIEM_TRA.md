# Kiểm tra LogLensApp 2.4.1 — đổi tên project và package — 11/12/2026

## Đổi tên LogLensApp

- Gradle root project / tên IntelliJ / tên app / header / thông báo: **LogLensApp**. Có cấu hình Run dùng chung `.run/LogLensApp.run.xml`, module `LogLensApp.app`.
- Android namespace / applicationId / Java package / test runner chuyển sang **vn.loglens.app**, mã nguồn chuyển tới `app/src/.../java/vn/loglens/app`. Maven dùng model ở package mới, artifact server là `loglensapp-server`.
- Sau đổi tên đã chạy lại parser 31, thống kê 30 assertions, Maven 10 tests, HTTP contract / inbox / route noti 32 assertions, UI 95 assertions. Build + Lint cả bản thường và FCM đạt, 0 issue Lint.
- `aapt dump badging` xác nhận tên app `LogLensApp`, package `vn.loglens.app`, versionCode 7. Package mới là ứng dụng riêng, không tự chuyển dữ liệu từ package demo cũ.
- APK / Postman / gói bàn giao được đặt tên LogLensApp. Artifact cũ chuyển vào `backups/loglens-before-rename-artifacts`; source trước rename ở `backups/loglens-before-loglensapp-rename.zip`.
- Trong IntelliJ cần Reload/Sync Gradle để nạp tên project/module mới. Thư mục workspace trên ổ đĩa đang dùng giữ nguyên vị trí hiện tại.

## Phạm vi bản API-ready

- Đã có client cho health, dự án, sự cố phân trang / chi tiết, trạng thái / phân công, ghi chú, hộp thư / đã đọc, đăng ký / hủy thiết bị. Endpoint và timeout đặt ở `app/src/main/assets/backend.json`; URL/token/chu kỳ và bật module cấu hình trong app.
- Hợp đồng OpenAPI, 15 request Postman, ví dụ Incident / ingest / notifications / projects / payload FCM và hướng dẫn bàn giao trong `api/`.
- Server Java demo cũ vẫn hỗ trợ sự cố/status/note/demo; module dự án/hộp thư/thiết bị cần backend mới thực hiện. Những module đó đã kiểm bằng HTTP fixture thật trong Android, chưa ghép server của người dùng.
- Có nhánh `-PenableFcm` với Firebase SDK Java, khởi tạo từ client config riêng, lấy/đổi token, POST devices, DELETE khi tắt và adapter data message. Chưa có Firebase project/credentials nên chưa thử gửi nhận FCM qua hạ tầng thật. API fixture thử routing và registration bằng token giả cục bộ.

## Kết quả thực tế

| Kiểm tra | Kết quả |
|---|---|
| Android `assembleDebug assembleDebugAndroidTest lintDebug` | Thành công |
| Android Lint | 0 lỗi, 0 cảnh báo |
| Nhánh `assembleDebug lintDebug -PenableFcm` | Thành công, 0 lỗi / cảnh báo Lint |
| OpenAPI | `swagger-cli validate`: hợp lệ; JSON examples parse được và đủ trường Incident bắt buộc |
| Postman | Xuất được 15 request, không chứa credentials production |
| HTTP contract / inbox / push routing | PASS: 32 assertions trên Android với fixture HTTP cục bộ |
| Java parser | PASS: 31 assertions |
| Java thống kê / lịch sử / dự án | PASS: 30 assertions |
| Repository / UI Android | PASS: 95 assertions |
| Maven server | 10 tests, 0 failures, 0 errors |
| Server → Android noti → metadata / chẩn đoán / trạng thái / ghi chú / demo | PASS: 29 assertions |
| Script `tools/send-log.ps1` → server | Đã đạt ở bản 2.3: Unicode, dự án HOLA FOOD, tác giả, timestamp nguồn; script không đổi |
| Chữ ký APK debug | `apksigner verify` đạt |
| APK thường | `apk/LogLensApp-Demo.apk`, 139.448 byte |
| SHA-256 APK thường | `05ac2be94025db5cd19e13fe54bd7920fa56355a23e6cff19216429bf13198ee` |
| APK nhánh FCM chờ cấu hình | `apk/LogLensApp-FCM-Integration.apk`, 2.661.990 byte |
| SHA-256 APK FCM | `0eb20b46c91024ca1cb322979f9a3689b132b955d2eb15d81831444e51d022c4` |
| JAR server | `server/target/loglensapp-server-1.0.0-jar-with-dependencies.jar` |

## Đã xác nhận

- API nhận exception bằng ingest key; key Dev không được gửi event và ingest key không được đọc danh sách sự cố.
- Contract fixture kiểm Bearer / contract header, base URL có prefix, URL không hợp lệ, phân trang đủ trang, vòng lặp cursor, JSON không hợp lệ, 401 / 429 / redirect, status / note trả 201, project normalization, device POST / DELETE 204, read queue thất bại rồi retry thành công, không tạo hộp thư trùng, giữ trạng thái read cục bộ và tải missing detail từ noti.
- Dữ liệu sync bằng URL/token cũ không được áp dụng sau khi cấu hình đổi. Push payload chỉ định incident ID / event ID / type, không điều khiển URL hoặc chạy lệnh; có chống lặp event gần đây.
- Sự kiện hợp lệ lưu trước phản hồi 202; worker chẩn đoán theo chế độ được cấu hình. Một eventId gửi lại không tăng lượt lỗi; dữ liệu tồn tại qua lần khởi động server mới.
- Tách root exception và code frame; vị trí class/hàm/dòng không bị thay bởi trường do AI tạo.
- Adapter AI được kiểm tra bằng HTTP server giả lập cục bộ: nhận schema JSON, log che dữ liệu, diễn giải/checklist đúng format; exception mạng / đầu ra không hợp lệ được ghi rõ là quy tắc dự phòng.
- Xử lý hoàn thành và lỗi tái diễn mở lại trên server.
- Cache Android giữ nguyên diễn giải server/AI khi nạp lại. Phản hồi polling cũ không ghi đè trạng thái hoàn thành mới.
- Nhận sự cố từ server lúc Activity ở nền, đăng notification Android thật với tag / PendingIntent của đúng incident ID.
- Gọi chính PendingIntent chứa trong notification đã đăng để khởi tạo Activity mới; màn hình mở đúng service và `ExceptionSource.java:321`, có phần chẩn đoán / nguyên nhân / hướng kiểm tra.
- Nút “Đánh dấu đã xử lý” cập nhật bằng HTTP tới server, sau đó test đọc lại từ server và xác nhận trạng thái.
- Tìm kiếm, lọc, nhập log thủ công, lưu sự cố, phân công, xem hộp thư và cảnh báo cục bộ vẫn hoạt động.
- Biểu đồ dùng timestamp từng lượt, loại sự kiện ngoài khoảng / trong tương lai, lọc nguồn / môi trường / mức độ / hệ thống. Chạm cột chọn khoảng, mở danh sách giữ bộ lọc. Các khoảng 1 giờ / 24 giờ / 7 ngày được kiểm tra ở lớp Java.
- Dữ liệu server cũ chỉ có tổng tích lũy không bị bịa timestamp; dữ liệu mẫu được gắn nhãn mô phỏng. Timestamp và lịch sử có giới hạn lưu giữ.
- Ghi chú lưu cục bộ hoặc server đúng nguồn; che mẫu bí mật, gửi lại cùng noteId không tạo bản trùng khi còn trong lịch sử. Trạng thái không đổi không tạo lịch sử giả. Ghi chú và trạng thái tồn tại sau khi server khởi động lại.
- Bấm tạo NPE ngay trong app, server tiếp nhận một sự kiện, Android đồng bộ đúng nguồn Mẫu / thử, môi trường Test và timestamp. Kiểm thử API bao phủ cả timeout, lỗi pool và từ chối tạo sự cố thử trong chế độ OpenAI.
- Dự án HRM và KPI có cùng stack trace / service vẫn được tách nhóm. Metadata dự án / tác giả / host / phiên bản tồn tại sau khi khởi động lại server. Thiếu metadata không bị gán tác giả hoặc dự án thật.
- Log phát sinh trước hai ngày nhưng vừa được gửi vẫn lọc đúng khoảng nguồn; thứ tự nguồn không bị đảo bởi một log cũ đến muộn hơn. API từ chối timestamp hỏng / không có múi giờ / quá xa trong tương lai, metadata sai kiểu / quá dài và khoảng ngày đảo ngược.
- Máy ảo chọn dự án HRM, preset 24 giờ và khoảng ngày giờ tùy chọn bằng DatePicker / TimePicker. Luồng nhập log chọn HOLA FOOD và tên Dev, lưu xong thấy đúng metadata trên trang chi tiết.
- Luồng đầu cuối gửi log EAM có tác giả, host, phiên bản và timestamp nguồn cách hiện tại hai giờ; noti có tên EAM, mở đúng trang chi tiết, timestamp nguồn / thời gian nhận giữ riêng biệt.

## Giới hạn kiểm thử cần phân biệt

- Chưa dùng khóa OpenAI thật, chưa có lời gọi AI thật trong lượt này. Chế độ `AI_MODE=openai` đã có code, còn chất lượng chẩn đoán thực tế, quyền truy cập model và quota cần đánh giá khi cấu hình tài khoản.
- Bộ kiểm thử thử bấm bằng accessibility lên khay noti của system image API 37 nhưng không ổn định; không ghi nhận thao tác chạm vật lý là đạt. Thay vào đó đã xác nhận notification thật và thực thi chính PendingIntent của nó, rồi kiểm tra màn hình / trạng thái server. Ảnh noti được chụp từ khay thông báo Android.
- Có một lần kiểm tra noti quá sớm sau khi cache cập nhật; đã sửa runner đợi notification manager đăng xong và chạy lại đạt.
- Server kiểm thử chạy trong sandbox ban đầu bị timeout từ máy ảo. Đã dừng và chạy server local với quyền mạng phù hợp; chạy lại luồng đầu cuối đạt.
- Lần đầu kiểm tra biểu đồ của sự cố thử chưa đạt do đồng hồ máy ảo chậm hơn host vài giây. Biểu đồ chủ động bỏ timestamp ở tương lai; runner đã chờ đồng hồ thiết bị tới thời điểm đó và chạy lại đạt.
- Lượt 2.4 dùng AVD riêng `LogLens_Api_Test` / `emulator-5580`, API 37 x86_64 / WHPX, dữ liệu trong `build/api-test-avds`. Không cài bản mới hoặc test lên điện thoại thật đang kết nối. Ảnh các bản trước lấy từ Pixel 2 / emulator-5554.
- Đã xem ảnh noti / chẩn đoán / hoàn thành và các ảnh mới `captures/loglens/11-notes-history.png`, `12-analytics.png`, `13-server-notes.png`.
- Đã xem ảnh bộ lọc dự án / thời gian `captures/loglens/14-project-time-filter.png` và metadata `15-project-metadata.png`.
- Đã xem ảnh cấu hình API mới `captures/loglens/18-api-settings.png` ở máy ảo kiểm thử 720×1280; form cuộn được khi thiếu chiều cao.
- Runner khôi phục preferences app/server cuối lượt; dọn các thông báo thuộc server kiểm thử. Lượt 2.4 dùng cổng 8789 và dữ liệu riêng `build/server-api-handoff-e2e.json`.
- Đã kiểm tra constructor bind `0.0.0.0` bằng API trên localhost trong Maven test. Chưa triển khai / kết nối tới HRM, KPI hoặc máy nguồn thực tế, chưa cấu hình firewall hay reverse proxy HTTPS.
- Tác giả do producer / người nhập khai báo. Chưa có tích hợp Git để xác minh người sửa dòng code. Metadata chi tiết thuộc mẫu log nhận gần nhất trong nhóm, chưa lưu mọi stack trace qua từng phiên bản.
- Chưa ghép Firebase thật, nhiều tài khoản / phân quyền nhóm, kiểm thử tải, triển khai production hoặc agent cài trên hệ thống ngoài project. Phiên polling dùng chu kỳ cấu hình, có backoff, chịu giới hạn nền Android. Flow đăng nhập / refresh token chưa có; token hiện nhập ở Cấu hình server.
- File picker log thủ công chưa có bài kiểm thử end-to-end riêng. Chưa kiểm tra mọi API Android 26–36.

## Chạy lại

Xem hướng dẫn đầu `README.md`: chạy `tools/start-loglensapp-server.ps1`, bật nhận noti trong app rồi bấm **Tạo sự cố thử**, hoặc chạy `tools/send-demo-exception.ps1` ở Terminal thứ hai. Mở tab **Thống kê** xem biểu đồ.

Kiểm thử API: `mvn -f server/pom.xml test`. Kiểm thử parser: `tools/check-loglens.ps1` với JAVA_HOME trỏ JDK 17. Runner Android mặc định là `FlowTestRunner`; runner server dùng `-PserverFlowTest` rồi gọi `vn.loglens.app.ServerFlowTestRunner` qua `am instrument` trên thiết bị kiểm thử.

Runner hợp đồng client: build `assembleDebug assembleDebugAndroidTest -PapiContractTest`, cài app/test, cấp quyền noti rồi `adb -s SERIAL shell am instrument -w vn.loglens.app.test/vn.loglens.app.ApiContractTestRunner`. Không cần server ngoài vì fixture HTTP chạy trên máy ảo. Build FCM riêng bằng `assembleDebug lintDebug -PenableFcm`; lần đầu cần mạng lấy SDK. Bản mặc định đã khôi phục để IntelliJ Run dùng APK thường.

## Khôi phục

Bản offline trước thay đổi server: `backups/loglens-offline-before-server/source.zip`. Bản MShop cũ: `backups/mshop-before-loglens.zip`. Sau lần đổi tên 2.4.1, package Android là `vn.loglens.app`, cài thành ứng dụng riêng với bản demo package cũ.

Bản trước các tính năng thống kê / ghi chú: `backups/loglens-2.1-before-insights-app.zip` và `backups/loglens-2.1-before-insights-server.zip`.

Bản trước tính năng dự án / metadata: `backups/loglens-2.2-before-projects-app.zip` và `backups/loglens-2.2-before-projects-server.zip`.

Bản trước chuẩn bị API/push: `backups/loglens-2.3-before-api-handoff.zip`.
