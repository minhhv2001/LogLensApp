# Thành phần và tài nguyên đi kèm

## Tài nguyên MShop cũ trong bản sao lưu

LogLensApp không sử dụng ảnh sản phẩm. Các ảnh dưới đây chỉ còn trong `backups/mshop-before-loglens.zip`, để khôi phục bản MShop cũ khi cần. Chúng đã được gỡ khỏi bộ tài nguyên của APK LogLensApp.

Ảnh được tải từ Unsplash, chỉ dùng làm hình minh họa cho catalog demo; tên sản phẩm, giá và thông số là dữ liệu giả, không phải thông tin bán hàng của chủ ảnh hoặc của các thương hiệu xuất hiện trong ảnh.

Unsplash License: https://unsplash.com/license

| Tệp trong res/drawable-nodpi | Ảnh nguồn |
|---|---|
| headphones.jpg | https://images.unsplash.com/photo-1505740420928-5e560c06d30e |
| sneakers.jpg | https://images.unsplash.com/photo-1542291026-7eec264c27ff |
| watch.jpg | https://images.unsplash.com/photo-1523275335684-37898b6baf30 |
| backpack.jpg | https://images.unsplash.com/photo-1553062407-98eeb64c6a62 |
| camera.jpg | https://images.unsplash.com/photo-1516035069371-29a1b244cc32 |
| chair.jpg | https://images.unsplash.com/photo-1598300042247-d088f8ab3a91 |
| skincare.jpg | https://images.unsplash.com/photo-1608571423902-eed4a5ad8108 |
| sunglasses.jpg | https://images.unsplash.com/photo-1511499767150-a48a237f0083 |
| keyboard.jpg | https://images.unsplash.com/photo-1587829741301-dc798b83add3 |
| phone.jpg | https://images.unsplash.com/photo-1511707171634-5f897ff02aa9 |
| lamp.jpg | https://images.unsplash.com/photo-1507473885765-e6ed057f782c |
| tshirt.jpg | https://images.unsplash.com/photo-1521572163474-6864f9cf17ab |

Một số sản phẩm mẫu dùng chung ảnh. Ảnh được đóng gói offline, app không tải ảnh qua mạng khi chạy.

## Gradle Wrapper

`gradlew`, `gradlew.bat`, `gradle/wrapper/gradle-wrapper.jar`: Gradle 8.11.1, Apache License 2.0.

Nguồn: https://github.com/gradle/gradle/tree/v8.11.1

Giấy phép: https://github.com/gradle/gradle/blob/v8.11.1/LICENSE

## Mã app và icon

Mã Java/XML, giao diện LogLens và các icon vector được tạo riêng cho project này. APK không đóng gói SDK AI hoặc thư viện UI bên thứ ba. Phần thủ công dùng bộ quy tắc offline; server có adapter OpenAI gọi HTTP khi được cấu hình, mặc định dùng chế độ demo.

## Server Java

Server dùng Gson 2.13.2 (Apache License 2.0), nguồn https://github.com/google/gson. Các bài kiểm thử dùng JUnit Jupiter 5.13.4 (Eclipse Public License 2.0), nguồn https://github.com/junit-team/junit5. Các thư viện kiểm thử không đóng gói trong APK; JAR server bundling do Maven Assembly tạo.
