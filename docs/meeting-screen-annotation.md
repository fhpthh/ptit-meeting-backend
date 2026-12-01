# Chú thích màn hình trong Meeting

Nghiệp vụ thuộc `modules.meeting`; không tạo module whiteboard. Chú thích là lớp vẽ
trên video screen share, không sửa tài liệu gốc và không lưu nội dung vào MySQL.

## Quyền

- OWNER (bao gồm giảng viên phụ trách lớp) và HOST luôn được chú thích.
- PARTICIPANT được chú thích khi `participantAnnotationEnabled` bật; mặc định tắt.
- VIEWER chỉ xem. Quyền tài khoản toàn cục không cấp quyền chú thích.
- Mọi API yêu cầu tài khoản hợp lệ, quyền truy cập phòng, phiên LIVE, không bị ban và
  kết nối LiveKit hiện hành. Nguồn phải là SCREEN_SHARE thực sự đã publish, không chỉ
  là quyền được publish. Thành viên chỉ sửa/xóa đối tượng của mình; OWNER/HOST được
  quản lý mọi đối tượng và xóa toàn bộ.
- PATCH cài đặt chú thích cho OWNER/HOST chỉ thay đổi cờ chú thích. API cài đặt phòng
  tổng quát vẫn OWNER-only. Cờ lưu trên setting của phòng và áp dụng cho các buổi của phòng.

## API

Các đường dẫn bên dưới nằm dưới `/api/v1/meeting-runtime-sessions/{sessionId}/annotations`.
ID phiên là `MeetingSession.publicId` hiện có.

| Method | Đường dẫn | Chức năng |
|---|---|---|
| GET | `?trackSid=...&shareId=...&version=...` | Snapshot; objects bỏ trống/null nếu đúng shareId và version hiện hành |
| POST | `/operations` | UPSERT, DELETE, CLEAR |
| GET | `/settings` | Đọc cờ cho phép thành viên chú thích |
| PATCH | `/settings` | OWNER/HOST cập nhật riêng participantAnnotationEnabled |

Thao tác gửi operationId UUID, trackSid, shareId, epoch, action, expectedVersion;
UPSERT/DELETE có objectId UUID. UPSERT có object gồm tool, color, width, points, text và
`breaks` tùy chọn (các chỉ số bắt đầu đoạn con, tăng dần, tối đa 128). Tẩy cắt phần nét
đi qua và cập nhật lại chính đối tượng đó, giữ nguyên tác giả/quyền/version; không xóa
cả nét khi chỉ chạm một phần. Văn bản được tẩy theo đối tượng chữ. Không ghi các mảnh
nét thành đối tượng mới và không dùng lớp sơn trắng che nội dung màn hình.
Tool hỗ trợ PEN, HIGHLIGHTER, LINE, ARROW, RECTANGLE, ELLIPSE, TEXT. Điểm là tọa độ
chuẩn hóa 0..1 trên phần video thực tế, không tính vùng đệm của object-fit: contain.

## Dữ liệu tạm và đồng bộ

Redis lưu metadata và hash đối tượng theo session, TTL 24 giờ kể từ lần ghi cuối.
Metadata chứa trackSid, presenterSid, shareId UUID, epoch và version. shareId mới
được tạo khi đổi track hoặc Redis mất trạng thái. CLEAR tăng epoch; thao tác của
epoch/shareId cũ bị từ chối. Xóa đối tượng giữ tombstone và tăng version để thao tác
đến chậm không tự phục hồi đối tượng. operationId cuối giúp nhận biết retry.

Khóa hàng MeetingSession tuần tự hóa đọc/ghi với đổi nguồn và kết thúc phiên. Lua
cập nhật metadata/đối tượng atomically trong Redis. Sự kiện phát sau commit qua topic
`meeting.annotation.v1`; lỗi phát không hủy thao tác đã ghi. FE chỉ nhận packet từ
server, không tin topic/payload do participant gửi. FE lấy snapshot khi vào muộn,
kết nối lại, thiếu version, trở lại tab và kiểm tra định kỳ. Request version hiện
hành chỉ trả metadata để giảm lưu lượng.

Giới hạn mỗi nguồn: 500 đối tượng (kể cả tombstone), 256 điểm/đối tượng, 500 ký tự
văn bản; packet tối đa 12.000 byte; 20 thao tác/giây/người, 120/giây/phiên. FE gom
cập nhật và gửi tuần tự, giữ nét đang viết tại máy để không chờ mạng.

Dừng share, presenter rời kết nối và kết thúc phiên xóa dữ liệu tạm. Đổi track xóa
trạng thái nguồn cũ. FE tắt native surface switching; đổi nguồn bằng dừng/chia sẻ
lại để bảo đảm thay track. Cuộn tài liệu/chuyển slide trong cùng nguồn dùng Xóa tất
cả chủ động. Tắt công cụ vẽ giữ nội dung; xóa toàn bộ cần xác nhận lần bấm thứ hai.

Fullscreen chỉ áp dụng cho vùng meeting trong trình duyệt. Không có desktop overlay
phủ lên ứng dụng PowerPoint bên ngoài. Nét do PowerPoint tạo thuộc PowerPoint.

## Schema

Chỉ thêm `meeting_room_settings.participant_annotation_enabled BOOLEAN NOT NULL DEFAULT FALSE`.
Local runtime dùng Hibernate update; môi trường quản lý schema dùng
`src/main/resources/db/sql/migrate_meeting_annotation_setting.sql` một lần. Không tạo
bảng annotation, enrollment hoặc bản sao quyền.

## Xác minh

Kiểm tra ma trận OWNER/HOST/PARTICIPANT/VIEWER, thu hồi quyền, quyền sở hữu nét,
late join, idempotency, source/shareId/epoch/version, xóa/dừng share và kết thúc phiên.
Chạy `mvn test`. FE cần kiểm tra formatter, TypeScript và production build; đồng bộ
LiveKit nhiều trình duyệt, fullscreen, cảm ứng và lỗi mạng cần môi trường có đăng nhập.
