# PHÂN TÍCH LỖI

Ứng dụng Android Java cho LogLensBE. URL mặc định: http://localhost:1703/loglens/api/v1; emulator đổi localhost thành 10.0.2.2, điện thoại thật dùng adb reverse tcp:1703 tcp:1703 khi nối máy tính. Triển khai máy khác dùng HTTPS và sửa Cấu hình server. URL cũ /loglens/api vẫn được backend hỗ trợ.

- Đăng nhập bằng username Dev; mật khẩu cấp đầu 123456 đã băm BCrypt ở server. Không kiểm tra cờ lần đầu. Đổi mật khẩu cần mật khẩu hiện tại và OTP email; quên mật khẩu dùng email và OTP. App tự nhận JWT và gửi X-Device-Id để xác thực phiên, không chứa khóa AI hay mật khẩu DB.
- Tổng quan: số sự cố đã gom, trạng thái, mức độ AI, số lượt lặp và lỗi ưu tiên. Sự cố chưa có AI thuộc Chưa phân loại; không giả severity/nguyên nhân bằng phân tích offline.
- Sự cố: lọc dự án/môi trường/thời gian/trạng thái/mức độ/exception và tìm kiếm; tải trang 30, Tải thêm/Làm mới. Chọn một thẻ luôn GET chi tiết đầy đủ, không dùng preview thay stack trace.
- Chi tiết: log mẫu nguyên văn đã che dữ liệu, root exception, class/hàm/dòng, tác giả do nguồn khai báo, thời gian/số lượt lặp, chẩn đoán AI nếu có. AI thiếu key/hết quota/lỗi vẫn mở log, tiếp nhận, ghi chú và hoàn thành bình thường. Có nút làm mới chi tiết để lấy AI khi sẵn sàng.
- Tiếp nhận lấy ID Dev từ JWT; chỉ người tiếp nhận hoặc ADMIN được ghi chú/hoàn thành/mở lại. Ghi chú là văn bản NOTE_RESOLUTION, không tạo lịch sử giả; ghi đồng thời ở phiên khác trả 409 và giữ bản nháp app.
- Thông báo: lấy hộp thư cá nhân, lọc đã/chưa xem, dự án, môi trường; bấm trong app hoặc noti Android mở đúng chi tiết lỗi bằng incidentId. Chỉ sau khi mở thành công mới xác nhận đã xem; mất mạng giữ hàng chờ gửi lại. READ_DATE duy nhất trên LL_NOTIFICATION: NULL chưa xem, có thời gian đã xem, dùng chung tài khoản. Không có bảng trạng thái theo máy.
- Log mới tạo noti ngay cả chưa có AI; AI xong cập nhật nội dung cùng noti, không spam noti mới. Polling lấy ID noti tăng dần, không quét lại toàn bộ lỗi/CLOB. Lần đồng bộ đầu lấy mốc hiện tại và số chưa xem, không bật lại hàng loạt noti lịch sử. FCM tùy chọn, cần cấu hình Firebase riêng; APK mặc định dùng polling.
- Thống kê: năm/dự án/môi trường/loại exception, biểu đồ đủ 12 tháng, cơ cấu loại lỗi, xếp hạng nhiều/ít lỗi có cả dự án 0 lỗi, top nhóm thường xuyên; bấm nhóm mở lỗi đại diện và quay lại giữ bộ lọc.

Danh mục: HRM, AOM, KPI, EAM, GPG, HOLARETAIL, FINANCE, ITOPUP. Mỗi mã có TEST và PRODUCTION trong LL_PROJECT; bộ lọc dự án gộp theo mã, bộ lọc môi trường tách riêng. STAGING được API hỗ trợ khi đã đăng ký ở DB.

Cấu hình endpoint ở app/src/main/assets/backend.json. Hợp đồng cuối tại api/openapi.yaml và api/README.md; Postman collection đã cập nhật theo backend thật. Dữ liệu api/examples chỉ là ví dụ, không được seed tự động trong app.

Build bằng JDK17, Android SDK35: gradlew.bat :app:assembleDebug. APK tại app/build/outputs/apk/debug/app-debug.apk. Không tự cài lên điện thoại của người dùng.

Trước khi chạy backend, người vận hành tự chạy các SQL chưa áp dụng trong repo LogLens: developer_auth.sql, exception_dedupe.sql, project_environments.sql; rồi projects_insert.sql và developers_insert.sql. Không chạy lại ALTER/INSERT Dev nếu đã thực hiện. Không cần notification_device_read.sql; mã dùng bảng receipt thiết bị đã được bỏ, không tự DROP bảng trên DB.

Backend cần JWT secret và SMTP cho login/OTP; AI và FCM chỉ bật khi có khóa/cấu hình thật. Chưa thực hiện chạy luồng app→Oracle thật do người dùng cấm truy cập DB. Assistant chỉ biên dịch mã; phần GPG thử bằng exception giả và HTTP loopback stub, không khởi động các backend.

Cấu hình FCM:

1. Tạo project Firebase LogLens, thêm app Android với package chính xác `vn.loglens.app`, tải `google-services.json` vào `app/google-services.json`. File này đã được gitignore.
2. Build `gradlew.bat :app:assembleDebug`. Gradle tự bật SDK FCM khi có file cấu hình, chuyển đúng client Android sang asset mà app sử dụng; không cần tự điền app ID/sender ID/API key hay thêm plugin Google Services. File service account của server không được đặt trong app.
3. Firebase Project settings → Service accounts → Generate new private key. Giữ file này trên máy server, ngoài Git/APK; cấu hình backend `loglens.push.project-id`, `loglens.push.service-account-file` và chỉ bật `loglens.push.enabled=true` sau khi đã đủ cấu hình. Project ID phải trùng giữa file Android và service account.
4. Kiểm tra Firebase Cloud Messaging API (HTTP v1) của project đã bật. Restart backend, cài bản app mới, đăng nhập và cấp quyền thông báo. App tự kết nối FCM và đăng ký thiết bị; người dùng chỉ bật/tắt Nhận thông báo trong Cài đặt. Điện thoại cần Google Play services.
5. Khi thử app local trên điện thoại thật, giữ `adb reverse tcp:1703 tcp:1703`. FCM đưa incident ID đến app; mở chi tiết vẫn cần kết nối tới API LogLens. Chưa có cấu hình Firebase thì app tiếp tục dùng polling.

Tab Cá nhân: avatar do Dev chọn/xóa, sửa họ tên/số điện thoại, thông tin tài khoản, email, mã Dev, vai trò, ngày tham gia/đăng nhập gần nhất; số sự cố đã xử lý/đang xử lý lấy từ API `/developers/me` theo ID Dev đăng nhập. Đổi mật khẩu, xác thực email, cấu hình kết nối và đăng xuất dùng các luồng hiện có. Ảnh được thu nhỏ, chuẩn hóa JPEG và lưu qua API; không cần Firebase Storage. Trước khi chạy backend mới, người vận hành tự chạy `LogLens/database/developer_profile.sql` thêm PHONE_NUMBER và AVATAR_IMAGE. Không tự chạy SQL từ app.

Menu cá nhân kéo từ cạnh trái sang phải hoặc mở bằng nút ba gạch. Có avatar/họ tên/email Dev, 6 mục điều hướng, số noti chưa đọc và đổi mật khẩu/cấu hình/đăng xuất. Chạm nền tối, vuốt sang trái hoặc Back để đóng. Theo yêu cầu người dùng: các lượt chỉnh sau chỉ sửa code, không tự build APK, chạy test hoặc cài app nếu chưa được yêu cầu.


Tab Top nằm ngay cạnh Thống kê: Tổng quan → Sự cố → Thống kê → Top → Thông báo → Cá nhân. Top Dev lấy trực tiếp API /statistics/developers/top, mặc định 01/01–31/12 năm hiện tại; lọc theo năm, tháng hoặc khoảng ngày, dự án/môi trường. Có xếp hạng theo số sự cố hoặc lượt exception, biểu đồ Top 10 kéo ngang với avatar trên đầu cột và danh sách Top 20. Ảnh thiếu hiển thị chữ viết tắt tên Dev. Chạm cột hoặc dòng Dev để xem số liệu, đồng hạng dùng cùng số hạng. Dữ liệu chưa xác định được tác giả hiển thị riêng. Không cần SQL mới; chức năng avatar dùng cột hồ sơ đã bổ sung trước đó. Chỉ sửa source, không build APK/test/cài app tự động.


Thông báo hệ thống dùng logo LogLens và nội dung ngắn: “Có lỗi HRM · TEST”, “Dev: HÀ VĂN MINH · Nhấn để xem chi tiết”. FCM và polling dùng chung cách hiển thị; không đưa summary AI, exception hoặc vị trí code lên banner. Nhấn vẫn đi tới đúng chi tiết sự cố và xóa banner vừa nhấn. Backend cũ thiếu metadata thì hiện thông báo chung, không tự đoán dự án/Dev.


Cá nhân → Cài đặt (cũng mở được từ avatar và drawer) có bật/tắt banner lỗi, ngôn ngữ và cỡ chữ. Lựa chọn lưu trong preferences của điện thoại, không cần DB/API mới. Tắt banner chặn cả FCM/polling và xóa banner lỗi đang hiện, vẫn đồng bộ hộp thư/trạng thái xem và giữ thông báo dịch vụ foreground theo quy định Android. Bật lại hiển thị trạng thái quyền Android và có lối mở cài đặt quyền.

Ngôn ngữ hỗ trợ Tiếng Việt, English hoặc theo hệ thống (ưu tiên ngôn ngữ được hỗ trợ, mặc định Việt khi không có). Các nhãn/hộp thoại/bộ lọc hiện có dùng tài nguyên bản dịch; giá trị bộ lọc và nội dung log/AI/tên Dev từ server được giữ nguyên. Cỡ chữ theo hệ thống hoặc 90/100/115/130%, có xem trước; áp dụng qua Configuration khi mở lại màn, giữ phiên đăng nhập, tab và bộ lọc đã lưu. Kết nối máy chủ vẫn có trong Cài đặt. Không tự build/test/cài APK hay push.


Khi mở từ icon: màn logo vẫn hiện, sau đó vào màn chính nếu phiên đăng nhập đã lưu còn hiệu lực. Không ép đăng nhập lại khi đóng/mở app. Phiên thiếu/hết hạn hoặc bị server thu hồi vẫn yêu cầu đăng nhập. Lưu mật khẩu chỉ là lựa chọn tự điền thông tin, độc lập với việc giữ phiên. Chức năng Đăng nhập lại do người dùng chủ động chọn vẫn có thể mở màn đăng nhập. Không thay đổi hạn JWT ở backend.


Phiên đăng nhập mặc định tối đa 5 ngày từ lần đăng nhập bằng tài khoản/mật khẩu. App lưu `expiresAt` do backend cấp, không tự gia hạn; kiểm tra lại khi mở/resume và trong nhịp cập nhật hộp thư khi đang mở app. Đổi mật khẩu/xác thực email giữ hạn phiên gốc. Restart backend mới và đăng nhập lại một lần để nhận token 5 ngày; token cũ giữ nguyên hạn cũ.


Nút OTP trong đổi mật khẩu/xác thực email/gửi lại mã đặt lại mật khẩu có nền tím và phản hồi chạm, spinner trong lúc HTTP đang gửi, chặn bấm lặp và đếm ngược 60 giây sau khi gửi thành công. Thời điểm gửi lại được lưu riêng theo server/email đã băm; không lưu mã OTP/mật khẩu. Đóng/mở lại form vẫn giữ đếm ngược; lỗi 429 dùng Retry-After của backend. Gửi lại sau 1 phút khác với hiệu lực mã 10 phút. Không build/test hay gửi mail thử tự động.


Profile: các số Lỗi đã xử lý/Đang xử lý được căn giữa cả ô và nhãn. Chỉnh sửa hồ sơ cho sửa email; frontend nhận session mới khi đổi địa chỉ và cập nhật cùng lúc token/profile để không hiện màn đăng nhập thoáng qua. Các nút chung có ripple/hover tím. Lưu hồ sơ, đổi/xóa ảnh, xác thực email, đổi/đặt lại mật khẩu, cập nhật trạng thái sự cố, lưu ghi chú và đánh dấu tất cả thông báo có trạng thái chờ thật kèm spinner và chặn bấm lặp; dọn animation khi view đóng. Không build/test/cài app/push tự động.
