# Hợp đồng PHÂN TÍCH LỖI / LogLensBE v1

Base URL: http://localhost:1703/loglens/api/v1. Backend giữ alias trước đây /loglens/api. Mỗi request app có X-Device-Id (UUID installation) và Bearer JWT khi đăng nhập. JWT gắn installation để xác thực, còn trạng thái xem noti chỉ là READ_DATE theo Dev, không theo máy.

| Luồng | Endpoint | Body / phản hồi chính |
|---|---|---|
| Info | GET / | application=LogLensBE |
| Đăng nhập | POST /auth/login | username,password → accessToken,expiresAt,deviceId,developer |
| Hồ sơ | GET /auth/me | Hồ sơ chính Dev |
| Đổi mật khẩu | POST /auth/password/send-code; /auth/password/change | currentPassword,newPassword,code → JWT mới |
| Xác thực email | POST /auth/email/send-code; /auth/email/verify | code → JWT mới |
| Quên mật khẩu | POST /auth/password/forgot; /auth/password/reset | email; email,code,newPassword |
| Đăng xuất | POST /auth/logout | Thu hồi các JWT cũ, gỡ FCM của máy đăng xuất |
| Cấp Dev | POST /developers (ADMIN) | username,name,code,email; mật khẩu 123456 lưu BCrypt |
| Dự án | GET /projects | projects (mã), projectEnvironments (id/project/environment/name), nextCursor |
| Tổng quan | GET /dashboard | project,environment,from,to (epoch ms) |
| Sự cố | GET /incidents | limit,cursor,project,environment,from,to,status,severity,q,function,exceptionType,analyzedOnly |
| Chi tiết | GET /incidents/{id} | Full stack log + analysis nếu có, hasAiAnalysis, analysisStatus, occurrences, assignedDeveloperId,resolutionNote,resolvedAt |
| Tiếp nhận/hoàn thành/mở lại | POST /incidents/{id}/status | status NEW/IN_PROGRESS/RESOLVED; người nhận từ JWT, không nhận owner giả |
| Ghi chú | POST /incidents/{id}/notes | text,previousText; văn bản thay thế NOTE_RESOLUTION, retry idempotent, xung đột trả 409 |
| Hộp thư | GET /notifications | limit,cursor,read,project,environment → notifications,nextCursor,unreadCount,latestId,developerId |
| Noti mới | GET /notifications/changes | afterId,limit → như hộp thư + nextAfterId,hasMore, ID tăng dần |
| Đã xem | POST /notifications/{id}/read | read:true; chỉ noti của Dev |
| Đã xem khi mở lỗi | POST /notifications/incident/{incidentId}/read | read:true; xác nhận sau GET chi tiết thành công |
| Xem tất cả | POST /notifications/read-all | upToId từ latestId; noti mới hơn vẫn chưa xem |
| Thống kê | GET /statistics | year,project,environment,exceptionType,projectOrder ASC/DESC |
| Đăng ký FCM | POST /devices | installationId,token,platform:android,provider:fcm |
| Hủy FCM | DELETE /devices/{id} | Chỉ installation đang đăng nhập |
| Nhận log nguồn | POST /logs | X-LogLens-Key riêng; eventId,project,environment,occurredAt,stackTrace và metadata |

Các timestamp đọc là epoch ms; occurredAt gửi nguồn là ISO8601 có timezone. limit 1–100, app dùng 30 khi xem danh sách; cursor giữ nguyên bộ lọc trong một lượt tải. Phân trang ID không phải snapshot đóng băng trạng thái.

Đăng nhập không kiểm tra lần đầu. Đổi mật khẩu luôn xác nhận email OTP; OTP 6 số, hạn10 phút,5 lần sai,gửi lại sau60 giây. Mật khẩu mới >=10 ký tự hoa/thường/số và <=72 byte. Quên mật khẩu trả thông điệp202 thống nhất, không tiết lộ email có tồn tại. Chưa có refresh token: hết phiên đăng nhập lại. ADMIN đầu do người vận hành cấp riêng; 4 tài khoản SQL đều DEV.

Không có AI vẫn trả nguyên log và dữ liệu code/thời gian, hasAiAnalysis=false,severity UNKNOWN. AI không có quyền làm lỗi nhận log/hiển thị log. Noti tạo lúc nhận; AI xong chỉ làm giàu cùng bản ghi. Thiếu quota giữ hàng đợi, retry hết lượt là DEAD; không lưu chẩn đoán giả.

Chống trùng: cùng project/eventId+payload →200 duplicate=true, không tăng occurrences; đổi payload cùng ID →409. Event mới cùng fingerprint đang mở trong24h im lặng →202 aggregated=true, một CLOB/job/noti, tăng bộ đếm. Khác release/môi trường/đã xử lý/hết hạn/sang tháng nguồn →mới. Fingerprint không phải KEY_HASH full payload. Receipt nhỏ giữ event/hash/ID/thời gian, không lưu stack lại. Source GPG còn gom60 giây trước khi gửi; bộ đếm backend chỉ đếm lượt thực sự nhận, sourceSuppressedSinceStart trong context thể hiện lượt bị nguồn chặn.

Dashboard đếm sự cố đã gom theo lần gần nhất; totalOccurrences/duplicateEvents là tổng lượt của các sự cố được lọc, không giả lịch sử chi tiết từng lượt. Thống kê năm dùng SUM(OCCURRENCE_COUNT),12 tháng theo múi giờ server, top20 loại + Khác, top50 dự án + Khác, top10 nhóm lặp >=2 lần. Project/environment cùng mã được xếp gộp khi không lọc môi trường.

Noti: READ_DATE NULL chưa xem, có ngày là đã xem chung tài khoản; gọi lại giữ thời điểm xem đầu. Không tạo bảng LL_NOTIFICATION_READ và không dùng deviceId để chia cờ xem. Các request vẫn có X-Device-Id để đối chiếu JWT. Noti FCM gồm incidentId,eventId,type,recipientId; app xác nhận đúng người nhận rồi mở chi tiết.

Triển khai SQL trong LogLens/database chỉ do người dùng chạy: developer_auth.sql,exception_dedupe.sql,project_environments.sql nếu chưa áp dụng; projects_insert.sql (16 cặp TEST/PRODUCTION),developers_insert.sql (4 Dev BCrypt). Không tự chạy SQL, sửa tài khoản DB hay push Git. SMTP/JWT cấu hình server trong application.properties.example; bản private không bị đọc/sửa. FCM cần project Firebase thật; mỗi Dev hiện một binding push theo schema, polling/hộp thư vẫn dùng được.

Thông báo mức độ: banner dùng Nghiêm trọng/Cao/Trung bình/Nhẹ từ severity AI. Trước kết quả ghi Chờ phân loại; SUCCEEDED + UNKNOWN ghi Chưa phân loại; DEAD ghi Chưa có phân tích AI. Server giữ một bản ghi hộp thư, không đổi READ_DATE; sau AI gửi incident.updated với eventId analysis-result:<notificationId>, thay banner theo cùng incidentId. FCM data bổ sung severity,analysisStatus bên cạnh project,environment,codeAuthor. Polling /notifications/changes hỗ trợ pendingIds (tối đa 50 ID của chính Dev), trả updatedNotifications; app kiểm tra lại nhóm đang chờ sau 30 giây, không quét toàn bộ log.

Sự cố đã đọc/chưa đọc: GET /incidents và /incidents/{id} trả read,readKnown,readAt theo Dev từ JWT. App chỉ gọi POST /notifications/incident/{id}/read khi tải chi tiết thành công, dù mở từ Sự cố hay Thông báo. Dùng lại LL_NOTIFICATION.READ_DATE, giữ lần đọc đầu, không thêm bảng/cột. Dev mới mở sự cố cũ chưa có noti sẽ có bản ghi đã đọc SKIPPED để giữ trạng thái trên server, không phát push lịch sử. Thẻ chưa đọc nền xám nhạt, đã đọc nền trắng; trạng thái xử lý NEW/IN_PROGRESS/RESOLVED độc lập với trạng thái đọc.

Lỗi tái diễn: cần người dùng chạy LogLens/database/incident_recurrence.sql trước khi restart backend. Thêm duy nhất LL_ERROR_LOG.ID_PREVIOUS_LOG (không FK) và index tra sự cố đã hoàn thành. Sau retry eventId và gom lỗi đang mở, sự cố mới tra lần hoàn thành gần nhất cùng project/environment theo fingerprint hoặc root exception + class + method + source function; nhánh metadata bỏ qua release và số dòng. Vị trí framework chung thiếu function nguồn chỉ dùng fingerprint chính xác. occurredAt phải từ thời điểm hoàn thành trở đi; log cũ gửi trễ không gắn nhãn tái diễn. Tạo trạng thái NEW, ghi chú/người nhận độc lập, giữ nguyên bản ghi cũ. API list/detail/noti trả previousIncidentId và isRecurring; FCM bổ sung previousIncidentId, banner có nhãn Lỗi tái diễn. App mở đầy đủ lần xử lý trước và quay lại sự cố mới. Những lần lặp tiếp theo vẫn gom theo cơ chế chống trùng hiện có. Đây là nhận diện cùng chữ ký lỗi, Dev cần xác minh nguyên nhân thực tế.

Cảnh báo tăng đột biến: người dùng chạy LogLens/database/exception_spike.sql trước khi restart. Thêm LL_ERROR_LOG.SPIKE_ALERT_DATE và index LL_INGEST_RECEIPT(ID_LOG,RECEIVED_DATE), không thêm bảng/FK. Mặc định 100 eventId khác nhau của cùng sự cố đã gom trong cửa sổ trượt 300 giây theo RECEIVED_DATE; retry eventId không tăng. Khi đã cảnh báo, bỏ qua đếm lại trong cooldown 300 giây; sau cooldown chỉ báo tiếp nếu cửa sổ hiện tại vẫn đủ ngưỡng. Cấu hình loglens.spike.threshold/window-seconds/cooldown-seconds trong application.properties.example; code có mặc định tương ứng. Mỗi đợt tạo một noti SPIKE cho từng Dev đang hoạt động, dùng key duy nhất lưu snapshot count/window/time; không tạo thêm CLOB log hoặc AI job. Project lock + cập nhật thời gian có điều kiện + cùng transaction biên nhận giúp không phát hai đợt khi nhiều backend nhận đồng thời.

FCM incident.spike có notificationId,spikeCount,spikeWindowSeconds,spikeAt; app dùng tag <incidentId>:spike riêng để AI cập nhật banner thường không ghi đè cảnh báo. FCM và polling dùng chung khóa trình bày theo đợt, không reo lại khi retry. Đọc lỗi trước đó không chặn một SPIKE mới. GET /incidents/{id} trả readThroughId; POST /notifications/incident/{id}/read nhận upToId tùy chọn để không đọc nhầm noti tới sau snapshot. Hàng chờ ack app có generation để ACK cũ không xóa yêu cầu đọc mới. Chỉ số latestSpike* trong chi tiết là snapshot gần nhất, không khẳng định lỗi vẫn đang tăng. Đếm theo sự cố đã gom hiện tại; khác kỳ gom/release hoặc lỗi đã hoàn thành tạo sự cố mới theo luồng hiện có. Source tự chặn log trước khi gửi thì các lượt bị chặn không nằm trong số eventId server nhận được.

Nhắc lỗi bỏ quên: người dùng chạy LogLens/database/incident_reminders.sql trước restart. Thêm STATUS_CHANGED_DATE và REMINDER_DATE vào LL_ERROR_LOG, không thêm bảng/FK. Mặc định bật, quét mỗi 60 giây, tối đa 20 sự cố/lượt; NEW + chưa có người nhận + AI CRITICAL sau 900 giây, hoặc mọi IN_PROGRESS sau 14400 giây thì nhắc tất cả Dev đang hoạt động. Tối đa một lượt nhắc mỗi 3600 giây cho cùng giai đoạn; nhận/hoàn thành/mở lại đặt lại mốc và xóa lịch nhắc cũ. Log lặp và ghi chú không đổi STATUS_CHANGED_DATE. Dữ liệu cũ khởi tạo NEW từ RECEIVED_DATE/CREATED_DATE, trạng thái khác từ MODIFIED_DATE (mốc ước tính vì trước đây chưa lưu giờ tiếp nhận). Các mốc trong application.properties.example có mặc định tương ứng trong code.

Worker claim có điều kiện và cùng transaction với tạo noti, chống trùng nhiều backend. Noti REMINDER dùng chung LL_NOTIFICATION; không gọi AI hay tạo log mới. FCM type incident.reminder, eventId reminder-notification:<id>, có notificationId,reminderReason,reminderAt,reminderSince,assignedDeveloper. App dùng tag <incidentId>:reminder, dedupe giữa polling/FCM và mốc đọc theo notificationId nên lần đọc lỗi cũ không chặn lượt nhắc mới. Chuyển trạng thái hủy các noti reminder PENDING; delivery kiểm tra lại trạng thái và giai đoạn trước khi gửi. API trả reminderActive=false cho lịch sử đã hết hiệu lực, polling không dựng lại banner đó. Chi tiết hiển thị mốc trạng thái và đợt nhắc gần nhất.

Ảnh ghi chú: người dùng chạy LogLens/database/note_images.sql trước restart, thêm duy nhất LL_ERROR_LOG.NOTE_IMAGES CLOB chứa metadata JSON (không lưu base64/file ảnh trong CLOB và không đổi NOTE_RESOLUTION). GET/POST /incidents/{id}/note-images và GET/DELETE /incidents/{id}/note-images/{imageId}; GET thumbnail=true trả JPEG nhỏ. Đọc ảnh cần JWT Dev/X-Device-Id; thêm/xóa chỉ Dev tiếp nhận hoặc ADMIN, kiểm tra lại trong transaction khóa sự cố. POST multipart file + uploadId UUID giữ nguyên khi retry. Mặc định 6 ảnh/sự cố, 5 MB/ảnh; JPEG/PNG được kiểm tra magic, giới hạn dimensions/pixels, re-encode bỏ metadata và tạo thumbnail. DB rollback dọn file vừa tạo; xóa file sau commit; retry xóa không tạo lỗi nếu metadata đã mất. Không tạo thêm bảng/FK, không gọi AI từ ảnh.

File riêng mặc định ./data/incident-images, nằm trong data/ đã được Git ignore. Cấu hình loglens.attachments.directory (mẫu dùng LOGLENS_ATTACHMENTS_DIR) phải trỏ volume dữ liệu bền vững; nhiều backend dùng chung volume. Khi chuyển máy/restore DB, chuyển cả thư mục ảnh hoặc trỏ đúng volume cũ. URL ảnh luôn qua API tương đối của server đang đăng nhập, không chứa đường dẫn Windows hay URL public. App chọn ảnh qua trình chọn tài liệu, xoay EXIF và nén JPEG giữ toàn khung, preview trước khi upload, giữ file tạm/UUID khi upload chưa xác nhận, hỗ trợ zoom và thumbnail tải nền. Ghi chú chữ và ảnh lưu bằng thao tác riêng, không làm mất draft chữ khi ảnh tải lại.
