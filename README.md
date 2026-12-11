# LogLensApp — PTDV Log Intelligence

Ứng dụng Android Java/XML và server Java 17/Maven cho phòng PTDV. Luồng chính: **exception từ hệ thống → server nhận log → chẩn đoán → noti Android → Dev mở chi tiết → đánh dấu đã xử lý trên server**.

Server mặc định chạy `AI_MODE=demo` bằng quy tắc để thử luồng tự động không cần khóa AI. Chế độ `AI_MODE=openai` gọi AI thật khi được cấu hình ở server. Mỗi sự cố hiển thị rõ nguồn chẩn đoán; class/hàm/dòng luôn lấy từ stack trace, không để AI tự tạo.

## Chuẩn bị ghép server — bản 2.4

Đã gom endpoint / timeout / phân trang vào `app/src/main/assets/backend.json`. Trong **Cảnh báo → Cấu hình server** có URL (hỗ trợ prefix), Bearer token, chu kỳ polling và công tắc API dự án / hộp thư. **Kiểm tra kết nối API** kiểm tra health và schema các API đang bật. API mới chưa có ở server demo thì để công tắc tắt.

Gửi đội backend [hướng dẫn ghép API](api/README.md), [OpenAPI](api/openapi.yaml), [Postman collection](api/LogLensApp.postman_collection.json) và các JSON trong `api/examples/`. Đã có client cho danh mục dự án, danh sách / chi tiết sự cố, status / phân công, notes, hộp thư / đã đọc, đăng ký / hủy thiết bị push. Bộ lọc và biểu đồ tiếp tục dùng cache của dữ liệu API. Token hết hạn cần cập nhật trong app; chưa có flow login / refresh token.

Gói tài liệu và config mẫu để bàn giao: `apk/LogLensApp-Backend-Handoff.zip`. APK thường: `apk/LogLensApp-Demo.apk`. APK có SDK FCM chờ điền cấu hình: `apk/LogLensApp-FCM-Integration.apk`; cần rebuild sau khi bổ sung client config Firebase.

Nhánh push FCM ở `app/src/fcm/`, bật build `gradlew.bat assembleDebug -PenableFcm` sau khi điền `firebase-client.json` theo hướng dẫn. Bản mặc định vẫn chỉ polling. Code FCM / đăng ký token đã chuẩn bị, **chưa có Firebase project và backend thật nên chưa xác nhận giao nhận FCM thật**. Không có khóa AI hoặc service account trong APK. Bấm noti chưa có cache sẽ gọi API chi tiết theo incidentId.

## Dự án, người code và thời gian log

Danh mục có **HRM, KPI, AOM, EAM, GPG, TOPUP, FINANCEL, HOLA FOOD**. Dự án là trường riêng với service: một dự án có thể có nhiều service; cùng stack trace ở hai dự án vẫn thành hai nhóm lỗi riêng. Tên dự án API được chuẩn hóa chữ hoa / khoảng trắng. Dự án mới ngoài danh mục gửi qua API vẫn được hiển thị trong bộ lọc.

Tab **Sự cố** có nút **Dự án** và **Thời gian**: tất cả, 1 giờ, 24 giờ, 7 ngày hoặc khoảng từ ngày giờ đến ngày giờ tự chọn. Có thể kết hợp tìm kiếm, mức độ, môi trường và trạng thái. Danh sách được sắp theo thời gian phát sinh / ghi nhận gần nhất. Thời gian tự chọn tính theo múi giờ thiết bị và bao gồm toàn bộ phút kết thúc.

Mỗi thẻ / trang chi tiết hiển thị dự án, người code, máy nguồn, phiên bản và thời gian. **Người code lấy từ `codeAuthor` do hệ thống gửi log khai báo, chưa đối chiếu Git, không suy đoán từ AI.** Thiếu dự án / tác giả hiển thị **Chưa xác định**. Nhóm Dev nhận xử lý là thông tin khác với tác giả code. Metadata và stack trace trên trang chi tiết thuộc mẫu log nhận gần nhất trong nhóm; bản demo chưa lưu riêng mọi stack trace qua từng phiên bản.

`occurredAt` là thời điểm phát sinh ở máy nguồn; `lastReceivedAt` là thời điểm server phân tích nhận log. Thiếu `occurredAt` thì bộ lọc / biểu đồ dùng lúc nhận, không tự đoán thời gian trong chuỗi log. Log gửi chậm có timestamp nguồn vẫn xuất hiện trong khoảng phát sinh gốc. Thời gian chẩn đoán tính bằng ms cho lần phân tích gần nhất, không bao gồm chờ trong hàng đợi.

## Chạy luồng tự động ngay

1. Trong Terminal PowerShell ở thư mục project, chạy server và giữ cửa sổ này mở:

```powershell
.\tools\start-loglensapp-server.ps1
```

2. Run cấu hình **app** trong IntelliJ để cập nhật Android. Mở tab **Cảnh báo**, cuộn tới **Kết nối & nhận noti tự động**. Mặc định máy ảo dùng `http://10.0.2.2:8787`, Dev API key `demo-dev-key`. Bấm **Bật nhận noti tự động** và cho phép thông báo.
3. Ngay trong app, bấm **Tạo sự cố thử** rồi chọn NPE, timeout hoặc lỗi pool kết nối. Server tạo exception có stack trace thật trong môi trường **Test**, gắn nhãn **Mẫu / thử**, và xử lý qua cùng hàng đợi chẩn đoán / noti. Nút này chỉ hoạt động khi server chạy `AI_MODE=demo`.

Cũng có thể dùng Terminal thứ hai để tạo exception Java thật và gửi về server:

```powershell
.\tools\send-demo-exception.ps1
```

4. Sau khoảng 5 giây, máy ảo có noti của hệ thống thử (`demo-null-service`, `demo-timeout-service`, `demo-pool-service` hoặc `payment-demo-system` nếu dùng script). Chạm noti để mở thẳng đúng sự cố: exception, class/hàm/dòng, diễn giải, giả thuyết nguyên nhân và checklist.
5. Bấm **Nhận xử lý** hoặc **Đánh dấu đã xử lý**. Với sự cố server, trạng thái chỉ đổi sau khi server xác nhận thành công. Nếu cùng lỗi xuất hiện lại, server mở lại và tăng số lượt.
6. Cuộn tới **Ghi chú & lịch sử xử lý**, ghi kết quả kiểm tra / cách khắc phục và bấm **Lưu ghi chú**. Sự cố server lưu ghi chú lên server; log nhập tay lưu trên máy. Thay đổi trạng thái, nhóm phụ trách và tự mở lại được ghi thành lịch sử.

Máy thật có thể nối server local qua `adb -s SERIAL reverse tcp:8787 tcp:8787`, rồi đặt URL trong app là `http://127.0.0.1:8787`. Không dùng `10.0.2.2` trên điện thoại thật. Mặc định server chỉ lắng nghe loopback; có tùy chọn bind mạng ở phần tích hợp bên dưới, chưa tự công khai server.

## Biểu đồ lỗi theo thời gian và hệ thống

Mở tab **Thống kê** (hoặc liên kết biểu đồ trên Tổng quan):

- Chọn **1 giờ**, **24 giờ** hoặc **7 ngày** vừa qua; mỗi cột tương ứng 5 phút, 2 giờ hoặc 24 giờ.
- Lọc nguồn **Server thực**, **Mẫu / thử**, **Nhập tay**; kết hợp môi trường, hệ thống và mức độ.
- Chạm một cột để xem thời gian và số lượt; bấm **Xem sự cố trong khoảng đã chọn** để mở đúng danh sách. Chạm thẻ hệ thống để xem các sự cố của hệ thống đó trong toàn khoảng. Danh sách giữ bộ lọc và có nút bỏ lọc từ thống kê.
- Biểu đồ đếm từng lượt có timestamp, không dùng tổng tích lũy làm số lỗi mới. Dùng `occurredAt` từ nguồn khi có, nếu thiếu dùng lúc API tiếp nhận; log nhập tay dùng lúc lưu. Timestamp do máy nguồn khai báo chưa được đối chiếu đồng hồ nguồn.

Giữ tối đa **256 timestamp gần nhất / nhóm** và **50 mục lịch sử / nhóm**. Dữ liệu thật cũ chưa có timestamp chi tiết vẫn giữ tổng số lượt và hiện số lượt thiếu thời điểm; không tự đưa chúng vào biểu đồ. Chỉ dữ liệu mẫu có timestamp mô phỏng để trình diễn. Khi xuất hiện cùng lỗi ở hai nguồn, dữ liệu mẫu, nhập tay và server được tách nhóm.

Tên người ghi chú là nhãn hiển thị trong demo, chưa phải danh tính đăng nhập. Nội dung tối đa 2.000 ký tự, che một số mẫu bí mật trước khi lưu. Server đồng bộ ghi chú giữa các máy; khi đang mở trang chi tiết, quay lại / mở lại sự cố để xem thay đổi từ máy khác.

## Bật AI thật ở server

Thiết lập trong Terminal chạy server; không gửi khóa vào chat, APK, Git hoặc ô Dev API key trong app:

```powershell
$env:AI_MODE = 'openai'
$env:OPENAI_MODEL = 'gpt-6.2-sol'
# Đặt OPENAI_API_KEY bằng biến môi trường của máy / secret manager trước khi chạy.
.\tools\start-loglensapp-server.ps1
```

Adapter gọi Chat Completions với JSON Schema cho diễn giải, nguyên nhân và checklist. Không gửi khóa xuống Android; đặt `store=false`. Log được che một số mẫu thông tin trước khi gửi, nhưng cần tự rà soát chính sách dữ liệu trước khi bật AI cho log thực tế. Nếu API lỗi, từ chối hoặc trả kết quả không hợp lệ, sự cố ghi rõ **Quy tắc dự phòng**, không giả là kết quả AI. Chưa thực hiện gọi AI thật trong lượt kiểm thử vì không có khóa cấu hình.

Model là biến cấu hình, cần model khả dụng với tài khoản. [Quickstart OpenAI](https://developers.openai.com/api/docs/quickstart), [Structured Outputs](https://developers.openai.com/api/docs/guides/structured-outputs), [GPT-6.2 Sol](https://developers.openai.com/api/docs/models/gpt-6.2-sol). Có thể cài plugin OpenAI Developers để hỗ trợ cấu hình API trong Codex.

## API để tích hợp hệ thống phát sinh lỗi

Producer gửi `POST /api/events`, header `Authorization: Bearer demo-ingest-key`, JSON:

```json
{
  "eventId": "ma-su-kien-duy-nhat-tu-he-thong",
  "project": "HRM",
  "codeAuthor": "Nguyễn Văn A",
  "sourceHost": "hrm-prod-01",
  "release": "v1.2.0",
  "occurredAt": "2026-12-10T09:42:17+07:00",
  "service": "payment-service",
  "environment": "Production",
  "log": "java.lang.NullPointerException: payment is null\n at vn.ptdv.PaymentService.pay(PaymentService.java:128)"
}
```

Server trả `202 QUEUED` sau khi lưu sự kiện; xử lý chẩn đoán ở worker. `GET /api/events/EVENT_ID` với ingest key để xem `QUEUED`, `DONE` hoặc `FAILED`. Gửi lại cùng eventId trong khoảng lưu giữ không đếm thêm lượt. Một eventId FAILED giữ trạng thái lỗi; không tự phát lại thành DONE. File dữ liệu server hỏng thì dừng thay vì tự xóa dữ liệu.

Các trường metadata mới là tùy chọn để producer cũ tiếp tục hoạt động. `project` / `codeAuthor` tối đa 80 ký tự, `sourceHost` 160, `release` 100. Thiếu host thì ghi IP kết nối (có thể là proxy), không tự xác định tên máy thực. `occurredAt` chấp nhận epoch milliseconds hoặc ISO-8601 có múi giờ; timestamp không hợp lệ hoặc vượt quá đồng hồ server 5 phút bị từ chối. Dữ liệu thật cũ không được tự gán cho một dự án / tác giả.

Có script gửi file log từ máy nguồn, không cần tự nối chuỗi stack trace vào JSON:

```powershell
$env:LOGLENS_URL = 'http://127.0.0.1:8787' # Thay địa chỉ backend nếu chạy ở máy khác.
# Đặt LOGLENS_INGEST_KEY trên máy nguồn nếu đã đổi key mặc định.
.\tools\send-log.ps1 -LogPath .\error.log -Project HRM -Service hrm-api `
  -Environment Production -CodeAuthor 'Nguyễn Văn A' -SourceHost hrm-prod-01 `
  -Release v1.2.0 -OccurredAt '2026-12-10T09:42:17+07:00'
```

Bỏ `-OccurredAt` / `-CodeAuthor` khi chưa có bằng chứng. Gửi lại cùng sự kiện sau lỗi mạng dùng cùng `-EventId` để server chống trùng; `eventId` mặc định được script tạo mới cho mỗi lần chạy.

Dev API dùng key riêng (`demo-dev-key`): `GET /api/incidents`, `GET /api/incidents/ID`, `PATCH /api/incidents/ID` hoặc `POST /api/incidents/ID/status`, body gồm `status` (`Mới`, `Đang xử lý`, `Đã xử lý`) và `owner`. Android đồng bộ chẩn đoán, tạo noti khi có nhóm mới hoặc tăng số lượt; không tạo lại noti chỉ vì đổi trạng thái.

API danh sách hỗ trợ `GET /api/incidents?project=HRM&from=1796860800000&to=1796947200000`. `from` / `to` là epoch milliseconds hoặc ISO-8601 đã URL-encode, hai đầu được tính bao gồm. Android lọc trên cache đã đồng bộ để vẫn xem được khi offline. Nhóm dữ liệu cũ thiếu lịch sử từng lượt có thể lọc theo thời điểm nhận gần nhất đã biết; biểu đồ vẫn không gán số lượt thiếu timestamp vào khoảng đó.

`POST /api/incidents/ID/notes` dùng Dev key, body `{"noteId":"id-duy-nhat","actor":"Dev A","text":"Kết quả kiểm tra"}`. Gửi lại noteId còn trong 50 mục lưu giữ không tạo ghi chú trùng. `POST /api/demo/events` dùng Dev key, body `{"eventId":"id-duy-nhat","kind":"null","project":"HRM"}`; kind cho phép `null`, `timeout`, `pool`, trả 202 và chỉ bật với `AI_MODE=demo`. Trong app chọn **Dự án thử** trước khi bấm tạo sự cố. Producer có thể gắn `"simulated":true` cho log thử; đây là metadata hiển thị, không phải ranh giới phân quyền.

`server/src/main/java/vn/loglens/server/DemoProducer.java` là ví dụ bắt exception thật, lấy stack trace qua `printStackTrace` rồi POST. Muốn tự động áp dụng cho hệ thống thật cần gắn phần gửi vào exception handler / logging appender của chính hệ thống đó; app Android không tự đọc log từ mọi máy.

Biến cấu hình server: `PORT` (8787), `LOGLENS_BIND_HOST` (`127.0.0.1`), `LOGLENS_DATA` (`server/data/state.json`), `AI_MODE` (`demo`/`openai`), `OPENAI_MODEL`, `OPENAI_API_KEY`, `LOGLENS_INGEST_KEY`, `LOGLENS_DEV_KEY`. Hai key demo chỉ phù hợp máy local; phải đổi khi triển khai.

Để máy nguồn khác gửi log trong mạng thử nghiệm, đặt `$env:LOGLENS_BIND_HOST = '0.0.0.0'` trước khi chạy server, rồi dùng IP/DNS của máy phân tích trong `LOGLENS_URL` của producer. Kết nối còn phụ thuộc cổng / firewall của hạ tầng; chưa tự mở cổng hoặc triển khai server từ project. Backend cũng có thể đứng sau reverse proxy HTTPS. App Android cho phép URL HTTPS; HTTP trực tiếp chỉ hỗ trợ các địa chỉ local đã cấu hình để chạy demo.

Giới hạn demo: hàng đợi tối đa 128, 200 nhóm sự cố, tối đa 2.000 event đã hoàn tất để chống trùng, log tối đa 262.144 ký tự / request tối đa 400 KB. File JSON không mã hóa; dữ liệu nằm ở `server/data` đã được gitignore. AI nhận tối đa khoảng 32.000 ký tự đầu/cuối và có ghi chú nếu log rút gọn. Android giới hạn một lần tải 4 MB; chưa có phân trang / lưu trữ quy mô lớn.

## Noti Android và giới hạn phiên demo

Noti trên thanh thông báo là thật, có PendingIntent tới đúng incident ID; mở từ app đang ở nền hoặc khởi tạo Activity mới đều có route. Có hộp thư trong tab Cảnh báo để mở lại, chạm thẻ hoặc **Mở phân tích lỗi** đi thẳng chi tiết.

Bản demo dùng foreground service do người dùng bật, kiểm tra server mỗi 5 giây và có thông báo phiên nhận đang hoạt động. Android 13+ cần quyền thông báo. Force-stop, tắt kênh thông báo, mất mạng hoặc giới hạn nền có thể dừng nhận; trạng thái cập nhật thất bại không giả thành thành công. [Quyền thông báo Android](https://developer.android.com/develop/ui/views/notifications/notification-permission), [foreground service](https://developer.android.com/develop/background-work/services/fgs/service-types).

**Chưa ghép Firebase/backend thật, phân quyền theo tài khoản/nhóm hoặc triển khai production.** Code push là nhánh tùy chọn đã chuẩn bị; bản APK thường dùng polling. Danh sách nhóm Dev hiện là nhãn định tuyến demo, không phải ranh giới truy cập. Muốn chạy dài hạn cần backend TLS, RBAC, quản lý secrets, lưu trữ/chính sách log và cấu hình Firebase; xem `api/README.md`.

## Chạy trong IntelliJ

Sau khi đổi tên, **Reload All Gradle Projects / Sync Gradle**, chọn cấu hình **LogLensApp** (hoặc Android App → app), module `LogLensApp.app`, Launch `Default Activity`. Chọn máy ảo hoặc điện thoại rồi bấm **Run ▶**. Tên project và tên app là **LogLensApp**, package mới `vn.loglens.app`.

Package mới được Android cài như ứng dụng riêng; dữ liệu demo của package `vn.mshop.demo` cũ không tự chuyển sang. Các bản cũ và dữ liệu nguồn vẫn được giữ trong bản sao lưu. Khi ghép Firebase, đăng ký Android app với package **vn.loglens.app**.

Môi trường: JDK 17, Android SDK Platform 35, Build-Tools 35.0.0. Gradle Wrapper 8.11.1 và AGP 8.9.2 đã có trong project. Thiết bị chạy Android 8.0 / API 26 trở lên; Android máy ảo không cần trùng compileSdk 35.

```powershell
.\gradlew.bat assembleDebug
```

APK sau build: `app/build/outputs/apk/debug/app-debug.apk`. Bản sao phát hành thử: `apk/LogLensApp-Demo.apk`.

## Những luồng đã có

| Màn hình | Chức năng |
|---|---|
| Tổng quan | Bộ lọc Test/Production, số nhóm lỗi đang mở, số lỗi nghiêm trọng, phân bố lượt lỗi, ưu tiên xử lý và thống kê theo hệ thống |
| Sự cố | Lọc dự án / ngày giờ; tìm cả tác giả và máy nguồn; xem metadata / chẩn đoán; phân công, trạng thái, ghi chú và lịch sử |
| Phân tích | Dán log hoặc nhập file UTF-8 tối đa 64 KB; chọn log mẫu; đọc exception gốc, class/hàm/dòng; diễn giải tiếng Việt và đề xuất kiểm tra; lưu / gom nhóm lỗi |
| Cảnh báo | Kết nối server, bật noti, tạo exception thử; hộp thư và mở chi tiết đúng lỗi; quy tắc cảnh báo cục bộ |
| Thống kê | Biểu đồ 1 giờ / 24 giờ / 7 ngày và từng hệ thống; lọc dự án / nguồn / môi trường / mức độ; mở danh sách từ cột biểu đồ |

## Thử một luồng demo

1. Mở **Sự cố**, chọn `NullPointerException` của `payment-service`.
2. Xem `PaymentService.processPayment(PaymentService.java:128)`, diễn giải, giả thuyết và checklist cho Dev.
3. Đổi nhóm phụ trách hoặc bấm **Nhận xử lý**, **Đánh dấu đã xử lý**. Trạng thái được lưu cục bộ.
4. Bấm **Tạo cảnh báo demo cho nhóm Dev** để xem thông điệp được chuẩn bị.
5. Sang **Phân tích → Dùng log mẫu**, chọn một exception; bấm **Phân tích log → Lưu vào danh sách sự cố**.
6. Log cùng exception, vị trí code, hệ thống và môi trường sẽ tăng số lượt của nhóm cũ. Lỗi đã xử lý xuất hiện lại sẽ mở lại trạng thái.

## Phạm vi demo và giới hạn

- Tab Phân tích vẫn có công cụ thủ công theo quy tắc, hoạt động offline. Luồng tự động dùng server ở phần đầu hướng dẫn; chế độ AI thật tùy cấu hình.
- Đã nhận log gửi vào API và đồng bộ từ server, nhưng chưa cài agent vào hệ thống Test/Production nào. Dữ liệu Android vẫn cache bằng SharedPreferences riêng `loglens_demo_v1`.
- Đã có noti Android khi bật phiên nhận. Chưa gửi email/Teams/Slack hoặc FCM. Nút chia sẻ mở trình chọn ứng dụng để người dùng chủ động chia sẻ.
- Một stack trace / lần. Khi dán nhiều exception độc lập, chỉ phân tích exception đầu và chuỗi `Caused by` của nó; không tách thành nhiều sự cố.
- Vị trí code lấy từ stack trace. Thiếu số dòng / Unknown Source thì báo thiếu, không suy đoán. Frame liên quan không mặc nhiên là nơi gây lỗi gốc; cần source đúng phiên bản triển khai.
- Che một số mẫu mật khẩu, token, bearer và email trước khi lưu. Đây không phải cơ chế phát hiện toàn bộ PII; kiểm tra lại trước khi chia sẻ.
- Dữ liệu mẫu có thời điểm ghi nhận tương đối để trình diễn. Các timestamp bên trong chuỗi log là ví dụ, không phải sự kiện production thực tế.
- Giới thiệu app / khôi phục dữ liệu mẫu: bấm nhãn **DEMO** trên đầu màn hình. Việc khôi phục thay dữ liệu LogLensApp cục bộ, có hộp thoại xác nhận.

## Cấu trúc để sửa tiếp

```text
app/src/main/java/vn/loglens/app/
├── monitor/
│   ├── LogAnalyzer.java    # Parse stack trace, che dữ liệu, quy tắc tiếng Việt
│   ├── Incident.java       # Mô hình sự cố
│   ├── DemoData.java       # Hệ thống, nhóm Dev và log ví dụ
│   └── MonitorStore.java   # Lưu dữ liệu, gom lỗi, trạng thái và cảnh báo
└── ui/
    ├── MainActivity.java   # 5 tab, chi tiết, biểu đồ, ghi chú và các thao tác
    └── MonitorUi.java      # Thành phần UI, màu sắc, kích thước
```

## Kiểm thử

Phân tích và thống kê Java thuần, không cần thiết bị:

```powershell
$env:JAVA_HOME = 'C:\Users\minhm\.jdks\ms-17.0.19'
.\tools\check-loglens.ps1
```

Build và kiểm tra tĩnh:

```powershell
.\gradlew.bat assembleDebug assembleDebugAndroidTest lintDebug
```

Kiểm thử repository và UI trên một máy ảo kiểm thử; thay `emulator-5580` bằng serial mong muốn từ `adb devices`:

```powershell
adb -s emulator-5580 install -r app/build/outputs/apk/debug/app-debug.apk
adb -s emulator-5580 install -r -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb -s emulator-5580 shell am instrument -w vn.loglens.app.test/vn.loglens.app.FlowTestRunner
```

Runner dùng preferences riêng cho kiểm thử domain. Phần UI tạm tạo một sự cố thử, rồi khôi phục preferences LogLensApp ban đầu trong `finally`. Screenshot được lưu trong external files của app ở thư mục `loglens-screenshots`. Vẫn nên dùng thiết bị kiểm thử, không dùng thiết bị production.

Kiểm thử server và adapter AI cục bộ:

```powershell
mvn -f server/pom.xml test
```

Kiểm thử đầu-cuối Android cần server demo đang chạy cổng 8789 với dữ liệu kiểm thử riêng (`PORT=8789`, `AI_MODE=demo`, `LOGLENS_DATA=build/server-e2e-state.json`). Build test runner bằng `gradlew.bat assembleDebugAndroidTest -PserverFlowTest`, cài APK app/test lên máy ảo, cấp quyền thông báo rồi chạy:

```powershell
adb -s SERIAL shell am instrument -w vn.loglens.app.test/vn.loglens.app.ServerFlowTestRunner
```

Runner xác nhận nhận log khi app ở nền, noti Android thật chứa đúng incident ID, gọi chính PendingIntent trong noti để mở Activity mới, kiểm tra class/hàm/dòng và chẩn đoán, đánh dấu đã xử lý, lưu ghi chú và đọc lại dữ liệu từ server. Đồng thời bấm nút tạo exception thử trong app, kiểm tra kết quả được đồng bộ với timestamp và nguồn mô phỏng. Vì accessibility của khay thông báo trên system image API 37 không ổn định, phần điều hướng được kiểm tra bằng PendingIntent thật thay vì khẳng định đã kiểm thử thao tác chạm vật lý lên khay. Preferences app/server được khôi phục cuối lượt thử; thông báo thuộc server kiểm thử được dọn.

## Khi phát triển thành giải pháp thực tế

Luồng dự kiến: agent/collector tại hệ thống → backend tiếp nhận và che dữ liệu → chuẩn hóa, gom nhóm và gắn phiên bản source → phân tích AI có dẫn chứng → định tuyến / gửi cảnh báo → Android hiển thị và cập nhật trạng thái.

Backend local và adapter AI đã có; để triển khai thật cần bổ sung xác thực / phân quyền Test và Production, chính sách lưu log, ranh giới dữ liệu được gửi AI, truy vết kết quả, retry / rate limit và kênh push. Giữ khóa AI và webhook ở backend, không nhúng trong APK. Không cho nội dung log điều khiển công cụ hay tự chạy lệnh; coi log là dữ liệu không tin cậy.

## Khôi phục bản MShop cũ

Mã nguồn, tài nguyên, test và hướng dẫn MShop trước chuyển đổi được lưu cục bộ trong `backups/mshop-before-loglens.zip`, APK cũ ở `apk/MShop-Demo.apk`. Các bản sao lưu và APK MShop cũ không đưa lên GitHub. Các ảnh sản phẩm và mã giỏ hàng/thanh toán đã gỡ khỏi bản LogLensApp đang build.
