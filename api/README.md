# Ghép backend LogLensApp — hợp đồng API 1.0

App 2.4 đã có HTTP client, polling, hộp thư API, đăng ký / hủy thiết bị FCM và điều hướng từ noti. Backend thật chưa được triển khai. `server/` vẫn là server Java demo để thử các API sự cố hiện có; **API projects, notifications và devices là phần mở rộng cần backend mới làm**. Có fixture Android kiểm tra những phần này, không giả rằng server demo đã hỗ trợ chúng.

## Điểm cấu hình

- `app/src/main/assets/backend.json`: đường dẫn endpoint, timeout, phân trang, URL mặc định. Khi tên endpoint đổi chỉ sửa file này. Tên trường JSON được ánh xạ ở `IncidentJson` / `ServerClient`.
- Trong app: **Cảnh báo → Cấu hình server** nhập URL và Bearer token, chu kỳ polling 5–300 giây, bật API dự án / hộp thư khi backend đã có. URL có thể là `https://host/loglens`; app nối endpoint `/api/...` vào sau. Không nhập `/api` hai lần.
- Token app là token Dev được backend cấp. Key ingest của hệ thống nguồn và khóa OpenAI / Firebase service account chỉ ở server, không đưa vào APK. Demo dùng `demo-dev-key`; thay khi ghép thật. Chưa có giao diện đăng nhập / refresh token, backend cần cấp Bearer token cho bản ghép này; khi 401/403 phiên polling dừng để người dùng cập nhật token.
- Mất mạng / lỗi server làm phiên polling tự giãn nhịp tối đa 300 giây; lỗi 429/503 có `Retry-After` dạng số giây được tôn trọng tối đa 3.600 giây. Không tự gửi lại status/note nhiều lần; người dùng nhận lỗi và có thể thử lại. Không gửi token sang redirect URL.
- HTTPS dùng chứng chỉ hệ thống. HTTP chỉ dành cho `10.0.2.2`, `127.0.0.1`, `localhost` trong cấu hình demo hiện tại. Không vô hiệu kiểm tra TLS. Backend đặt dưới reverse proxy HTTPS nếu app gọi qua mạng.
- `openapi.yaml`: hợp đồng gửi đội backend. `LogLensApp.postman_collection.json`: import Postman, đặt `baseUrl`, `devToken`, `ingestKey`, `incidentId`, `notificationId`, `installationId`. Mẫu dữ liệu: `examples/`.

## API cần ghép

| Chức năng | Method và đường dẫn mặc định | Kết quả |
|---|---|---|
| Kiểm tra kết nối | GET `/api/health` | 200 `{"status":"ok"}` |
| Danh mục dự án | GET `/api/projects` | 200 `{"projects":["HRM",...],"nextCursor":null}` |
| Đồng bộ sự cố | GET `/api/incidents?limit=100&cursor=...` | 200 `{"incidents":[Incident,...],"nextCursor":null}` |
| Mở chi tiết từ noti | GET `/api/incidents/{id}` | 200 Incident đầy đủ |
| Nhận xử lý / hoàn thành / mở lại / đổi nhóm | POST `/api/incidents/{id}/status` | 200 Incident đã cập nhật |
| Ghi chú | POST `/api/incidents/{id}/notes` | 200/201 Incident đã cập nhật |
| Hộp thư thông báo | GET `/api/notifications?limit=100&cursor=...` | 200 `{"notifications":[Notification,...],"nextCursor":null}` |
| Đánh dấu đã đọc | POST `/api/notifications/{id}/read` | 200 JSON hoặc 204 không body |
| Đăng ký / cập nhật token FCM | POST `/api/devices` | 200/201 JSON hoặc 204 |
| Hủy đăng ký thiết bị | DELETE `/api/devices/{installationId}` | 200 JSON hoặc 204 |
| Hệ thống gửi exception | POST `/api/events` (ingest key) | 202 job; không gọi từ Android |
| Theo dõi job | GET `/api/events/{eventId}` (ingest key) | 200 job |
| Tạo sự cố thử | POST `/api/demo/events` | Tùy chọn demo, 200/202; 403 khi tắt |

Không bọc các kết quả trên trong `data`. Chi tiết / status / note trả **cùng schema Incident**, có `log` để app lấy class/hàm/dòng từ bằng chứng. `analysis.summary`, `cause`, `steps` là nội dung AI của server. App không gọi AI trực tiếp. Phải tăng `updatedAt` đơn điệu theo từng incident khi trạng thái, nhóm, ghi chú hoặc chẩn đoán đổi; nếu không cache sẽ bỏ qua phiên bản đó.

ID incident duy nhất giữa các hệ thống/backend ghép, nên dùng UUID. `owner` là nhóm nhận xử lý; `codeAuthor` là người sửa đoạn code được metadata/Git cung cấp, không đánh đồng hai trường. Thiếu tác giả / project để chuỗi rỗng. Tất cả timestamp phản hồi là **số nguyên epoch milliseconds**, không trả chuỗi ngày giờ. Chỉ `occurredAt` ở API ingest nhận thêm ISO-8601 có timezone. Hai đầu khoảng thời gian tính bao gồm.

Danh sách hiện được đồng bộ về cache rồi tìm / lọc theo dự án, tác giả, host, thời gian và tính biểu đồ ở app. Server có thể hỗ trợ query `project`, `from`, `to` cho hệ thống khác; app sync toàn bộ dữ liệu người dùng được phép xem để bộ lọc offline không thiếu ngữ cảnh. Phân trang bằng `nextCursor` ổn định cho một lần đồng bộ; không lặp cursor / ID giữa các trang. Mỗi trang dưới 4 MB, mặc định tối đa 50 trang. Khi trang sau lỗi, app giữ cache trước đó, không áp dụng danh sách dở dang. Không xóa dữ liệu chỉ vì không xuất hiện trong một trang; API xóa / tombstone chưa thuộc hợp đồng này.

## Hộp thư và trạng thái đã đọc

Tắt API hộp thư: app tạo thông báo từ incident mới / tăng occurrences như demo. Bật API hộp thư: app lấy notification của backend, không tự tạo thêm thẻ hộp thư từ incident để tránh trùng. Backend gắn `incidentId`; app có thể tải chi tiết bằng ID khi chưa có trong cache.

Mở thẻ / Đọc tất cả đánh dấu cục bộ ngay, giữ `pendingRead` và gửi từng POST read; gọi lại endpoint read phải idempotent. Mất mạng sẽ gửi lại lúc Đồng bộ ngay / phiên polling sau. Sự cố chỉ đổi trạng thái khi server xác nhận; ghi chú có `noteId` để retry không nhân đôi. Quyền xem và trạng thái read cần được backend ràng buộc theo danh tính của token, không tin `actor` là tài khoản xác thực.

## Push Firebase đã chuẩn bị

Nhánh FCM dùng source `app/src/fcm/`, bật bằng `gradlew.bat assembleDebug -PenableFcm`. Bản mặc định chỉ polling và build offline được. Đã pin SDK Java `firebase-messaging:24.1.2` tương thích nền compileSdk 35 hiện tại; không dùng module KTX. Theo [tài liệu nhận FCM](https://firebase.google.com/docs/cloud-messaging/android/receive-messages) và [release notes SDK](https://firebase.google.com/support/release-notes/android).

1. Tạo Android app Firebase package **`vn.loglens.app`**. Copy `app/src/fcm/assets/firebase-client.example.json` thành `firebase-client.json` ở cùng thư mục (được gitignore), điền `applicationId` (mobilesdk_app_id), `apiKey` (current_key), `senderId` (project_number), `projectId` từ cấu hình Firebase Android. Đây là client config; **không copy service account private key vào app**. Code khởi tạo `FirebaseOptions` trực tiếp nên không cần google-services Gradle plugin.
2. Build với `-PenableFcm`, cho phép thông báo và bấm **Bật / đăng ký push FCM** trong Cảnh báo. Chỉ thao tác này mới bật SDK/token. App gọi POST devices với `installationId`, `token`, `platform=android`, `provider=fcm`. Token đổi sẽ đăng ký lại. Chưa có Google Play services / cấu hình Firebase thì hiển thị chưa sẵn sàng, không báo đăng ký thành công.
3. Backend lưu token theo người dùng + installationId. Gửi bằng Firebase Admin SDK / FCM HTTP v1 sau khi lưu Incident và Notification. Dùng payload **data-only** trong `examples/fcm-message.json`, ba trường `type` (`incident.created`/`incident.updated`), `eventId` duy nhất, `incidentId`. Không gửi stack trace / token người dùng / URL trong payload. Không gửi thêm `notification` object với hợp đồng hiện tại: app tự tạo noti và route, tránh hai noti / route khác nhau. Ưu tiên high chỉ cho cảnh báo cần hiển thị; Android/FCM vẫn có giới hạn nền, không đảm bảo tức thời.
4. App hiện noti chung, chạm noti dùng Bearer token gọi API chi tiết. Payload không được chọn server URL, không chạy lệnh. Trùng eventId gần đây bị bỏ qua. Hộp thư API là nơi xem lại khi FCM bỏ lỡ; polling có thể bật bổ sung. Noti thuộc URL server cũ không được tự chuyển sang server mới.
5. Tắt push: app chặn hiển thị cục bộ và gọi DELETE devices. Mạng lỗi có thông báo backend chưa xác nhận hủy; backend phải xử lý token không còn hợp lệ và kiểm tra quyền trước khi gửi. Chưa có Firebase project / token thật trong repo nên **chưa kiểm thử giao nhận qua hạ tầng FCM thật**.

## Kiểm chứng khi ghép

Backend dựng theo schema → kiểm tra health trong app → bật projects/inbox từng phần → gửi exception HRM bằng `tools/send-log.ps1` → Đồng bộ ngay → xem metadata / lọc thời gian → nhận xử lý / ghi chú / hoàn thành → đọc hộp thư → đăng ký thiết bị và gửi FCM mẫu → chạm noti khi app ở nền và khi chưa cache incident. Khóa ingest không đọc được dữ liệu Dev; token Dev không được thay ingest key. Không dùng credentials thật trong Postman collection commit lên repo.

Mọi endpoint bổ sung chưa có ở server demo được kiểm bằng fixture HTTP trên Android với `-PapiContractTest`. Fixture kiểm headers, pagination, cursor lỗi, 401/429/redirect, notes/status, projects/inbox, read retries, device register/delete và route khi noti chưa có cache. Kết quả chạy thực tế ghi ở `KIEM_TRA.md`.
