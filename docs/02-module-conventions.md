# Convention cho module nghiệp vụ

## 1. Cấu trúc chuẩn

Mỗi feature đặt tại `org.ptit.meeting.modules.<feature>`:

```text
modules/<feature>
|-- constant
|-- controller
|-- dto
|   |-- request
|   `-- response
|-- entity
|-- mapper
|-- repository
`-- service
    `-- impl
```

`constant` là package chuẩn bắt buộc của mỗi module. Mỗi module tạo class
`<Feature>ErrorConstants` để tập trung message key lỗi do module sở hữu. Khi chưa có nhiều lỗi,
class bắt đầu bằng các key thực tế tối thiểu như `NOT_FOUND`; không tạo key dự phòng không có
use case. Các package mở rộng như `event`, `scheduler`, `listener`, `exporter` hoặc `importer`
chỉ tạo khi feature thực sự cần.

## 2. Quy tắc đặt tên

Tên class được Spring/JPA quản lý phải duy nhất trong toàn ứng dụng, không chỉ trong từng package. Khi hai
module có cùng thuật ngữ nghiệp vụ, entity và repository phải thêm ngữ cảnh phân biệt để tránh trùng bean name,
JPA entity name và table ownership. Ví dụ:

```text
modules.meeting.entity.Room                          -> rooms
modules.meeting.entity.MeetingSession                -> meeting_sessions
modules.timetable.repository.MeetingSessionRepository
modules.meeting.repository.MeetingRuntimeSessionRepository
```

Tên API, DTO và service có thể giữ thuật ngữ nghiệp vụ công khai nếu chúng không tạo bean/entity xung đột.

`Room` và `MeetingSession` là entity dùng chung duy nhất, do module `meeting` sở hữu.
Tên `MeetingRuntimeSession*` ở API/service/DTO được giữ để tương thích client hiện có.
ID số của TKB là khóa chính; `publicId` là UUID dùng cho API meeting và các liên kết
ghi hình, điểm danh và thành viên phòng độc lập. Không tạo bản ghi runtime riêng cho một session TKB.

Thành viên dùng chung do `timetable.entity.ClassEnrollment` sở hữu, lưu duy nhất
trong `class_enrollments`; không còn `MeetingRoomMember`/`meeting_room_members`.
Giữ tên resource TKB để giảm thay đổi luồng import và contract hiện có. Một bản ghi
gắn `classSectionId` hoặc `roomId`, không đồng thời cả hai. Phòng gắn lớp chỉ đọc/ghi
thành viên theo lớp; `roomId` chỉ dành cho phòng độc lập. `userId` thay cho
`studentId` vì thành viên có thể là người dùng khác sinh viên. Vai trò meeting lưu
ngay trên bản ghi; trạng thái lưu `ENROLLED`/`DROPPED`, API meeting ánh xạ sang
`ACTIVE`/`INACTIVE`. Không thêm bảng quyền hoặc bản ghi thành viên phòng cho sinh
viên đã thuộc lớp. Giảng viên phụ trách được suy ra từ lớp, không lưu OWNER của lớp.
Danh sách/sĩ số sinh viên lọc theo `User.accountType = STUDENT` đã có, không thêm
trường loại thành viên. Thêm một tài khoản STUDENT vào phòng lớp đồng nghĩa ghi danh
vào lớp; chưa có khái niệm khách dự giờ riêng cho tài khoản STUDENT.

Ngoại lệ có chủ đích để không thay đổi logic TKB do nhóm khác triển khai:
`timetable.repository.RoomRepository` và `timetable.repository.MeetingSessionRepository`
tiếp tục đọc/ghi các entity dùng chung theo ID số. Các truy vấn phân quyền trong
`meeting.repository.MeetingRoomRepository` chỉ đọc phân công giảng viên và thành viên
của TKB; quyết định quyền đặt trong `MeetingAuthorizationServiceImpl`. Các service
meeting quản lý thành viên sử dụng trực tiếp `timetable.repository.ClassEnrollmentRepository`
như repository của entity chung, tương tự cầu nối phòng/session. Không tạo repository
thứ hai hoặc service chuyển tiếp cho cùng dữ liệu; không mở rộng ngoại lệ sang nghiệp vụ khác.

Khởi tạo setting của phòng dùng chung đi qua `meeting.service.MeetingRoomService`, kể cả khi
room được import bởi TKB. Không tạo setting trong entity callback/mapper. TKB dùng service
`auth.UserService` để tìm giảng viên active, và service meeting để phát thay đổi quyền sau phân công.
Phân công/vai trò/setting chỉ cập nhật LiveKit sau commit; đối soát định kỳ dùng dữ liệu hiện hành,
không lưu thêm bản sao quyền hoặc token vào bảng mới. Giới hạn phòng hiện hành là 100 người.

Sự kiện dùng lại `Room.roomType = EVENT` và các API/service meeting hiện có.
Trang chủ và trang Sự kiện dùng chung `GET /api/v1/meeting-rooms/events/agenda`.
Tham số `thisWeek=true` giới hạn các phiên có lịch đến hết Chủ nhật theo giờ Việt Nam
và trả tối đa ba phiên mỗi trang, vẫn ưu tiên phiên đang diễn ra. Lịch sử dùng `history=true`.
Theo yêu cầu của dự án cho luồng này, JPQL dùng chung nằm trực tiếp trong
`MeetingRuntimeSessionRepository`. Truy vấn dùng `Slice` vì giao diện chỉ cần biết còn trang sau hay không.
`MeetingAuthorizationService.requireRoomAccess` trả vai trò truy cập: phòng EVENT
ACTIVE cho mọi tài khoản hợp lệ đã đăng nhập, dùng vai trò thành viên ENROLLED nếu có,
còn lại là VIEWER. Không tạo enrollment cho người xem/tham gia sự kiện.
`requireActiveMember`, `requireRoomOwner` và `requireRuntimeSessionHost` tiếp tục
kiểm tra thành viên thực tế hoặc giảng viên phụ trách; quyền tham gia sự kiện không
cấp quyền quản lý hay quyền xem danh sách thành viên. CLASS/MEETING vẫn yêu cầu
thành viên. Các luồng join, admission/reconciliation, chat, giơ tay, đọc phiên, bản ghi
và trạng thái AI dùng cùng chính sách truy cập này.

Khán giả EVENT có thể giơ/hạ tay; quyền phát biểu tạm thời do OWNER/HOST cấp/thu hồi,
gắn với SID kết nối trong metadata LiveKit do backend quản lý. Không đổi vai trò,
ghi enrollment hoặc lưu quyền tạm trong DB/Redis. Cùng một quyền cấp mic/camera theo
hai setting của phòng; thu hồi xóa cả hai, VIEWER vẫn không được trình chiếu.
Quyền lưu bằng eventSpeakingSid; marker micro cũ không tự cấp thêm camera.
Đối soát EVENT đọc snapshot LiveKit sau khi
khóa phiên, dùng cùng khóa với API cấp/thu hồi để không phục hồi quyền đã thu hồi.
CLASS/MEETING giữ luồng phân quyền và đọc snapshot hiện có.

Đồng chủ trì sự kiện dùng lại vai trò HOST trong enrollment của chính phòng EVENT;
không thay đổi vai trò tài khoản hay tạo bảng quyền mới. OWNER cấp/thu hồi qua API thành
viên hiện có; thu hồi về VIEWER vẫn cho phép xem sự kiện. Danh sách thành viên trả thêm
fullName/userCode để hiển thị người hỗ trợ, đọc theo lô qua UserService sau kiểm tra quyền.

Giả sử feature là `room` và resource chính là `Room`:

| Vai trò | Package | Tên chuẩn |
|---|---|---|
| REST controller | `room.controller` | `RoomController` |
| Service interface | `room.service` | `RoomService` |
| Service implementation | `room.service.impl` | `RoomServiceImpl` |
| JPA repository | `room.repository` | `RoomRepository` |
| Query constant | `room.repository` | `RoomQueries` |
| Entity | `room.entity` | `Room` |
| Mapper | `room.mapper` | `RoomMapper` |
| Create request | `room.dto.request` | `RoomCreateRequest` |
| Update request | `room.dto.request` | `RoomUpdateRequest` |
| Search request | `room.dto.request` | `RoomSearchRequest` |
| Response | `room.dto.response` | `RoomResponse` |
| Error constants | `room.constant` | `RoomErrorConstants` |

Quy định:

- Package viết thường, tên feature dùng một từ hoặc từ ghép viết liền rõ nghĩa.
- Class dùng PascalCase; field và method dùng camelCase; constant dùng UPPER_SNAKE_CASE.
- Không dùng tên chung chung như `Manager`, `Processor`, `Helper` nếu vai trò có thể diễn đạt cụ thể.
- API input kết thúc bằng `Request`; API output kết thúc bằng `Response`.
- Chỉ dùng suffix `DTO` cho model dùng chung không thuộc riêng input hoặc output.
- Interface service không có prefix `I`.
- Implementation luôn kết thúc bằng `ServiceImpl` và nằm trong `service.impl`.
- Error constant class luôn kết thúc bằng `ErrorConstants`, là class `final` và có constructor private.

## 3. Dependency nội bộ module

Chú thích màn hình thuộc `modules.meeting`, dùng `MeetingAnnotationService` và
`MeetingErrorConstants`. Chỉ cờ cho phép thành viên chú thích được lưu trong setting
phòng; nét vẽ là Redis tạm, gắn với track/shareId/epoch của lần chia sẻ. OWNER/HOST
được cập nhật riêng cờ này qua API annotations/settings; quyền sửa các setting phòng
khác vẫn OWNER-only. Xem `meeting-screen-annotation.md`.

Bảng trắng cũng thuộc Meeting, dùng chung `MeetingDrawingService` với chú thích cho
quyền truy cập buổi họp, validation và thao tác đối tượng. Bảng lưu từng đối tượng
trong DB theo phiên/trang; số trang/trang đang mở và epoch/version nằm trên `MeetingSession`.
Các phiên cùng phòng không dùng chung nội dung. Chỉ OWNER/HOST được viết, sửa, xóa và quản lý
bảng; PARTICIPANT/VIEWER chỉ xem. Đã bỏ cờ cộng tác bảng và API whiteboard/settings;
quyền chú thích màn hình không cấp quyền viết bảng. Nguồn NONE/SCREEN/WHITEBOARD thuộc session, dùng cùng khóa với
API share. Dùng lại DTO điểm/công cụ/đối tượng chú thích hiện có, không tạo bộ model
vẽ song song. Xem `meeting-whiteboard.md`.

```text
controller
    -> dto.request / dto.response
    -> service

service.impl
    -> service
    -> repository
    -> mapper
    -> entity
    -> dto
    -> constant

repository -> entity
mapper     -> entity + dto
```

Không được:

- Inject repository vào controller.
- Trả entity trực tiếp từ controller.
- Đặt validation nghiệp vụ trong mapper.
- Đặt câu query hoặc thao tác `EntityManager` trong service.
- Inject controller vào bất kỳ layer nào.
- Truy cập trực tiếp repository của module khác.

## 4. Khi module có nhiều resource

Một module có thể chứa nhiều resource nếu chúng thuộc cùng một feature và vòng đời nghiệp vụ.
Không tạo thêm một tầng package theo layer toàn cục. Ví dụ hợp lệ:

```text
modules/meeting/entity/Meeting.java
modules/meeting/entity/MeetingParticipant.java
modules/meeting/repository/MeetingRepository.java
modules/meeting/repository/MeetingParticipantRepository.java
```

Nếu một nhóm resource có nghiệp vụ độc lập, API và vòng đời riêng, ưu tiên tách thành module mới.

## 5. Quan hệ giữa các module

- Gọi qua service interface của module sở hữu dữ liệu.
- Không dùng repository của module khác để đi tắt business rule.
- Tránh dependency vòng tròn. Nếu A cần B và B cần A, xem lại ranh giới module hoặc tách một
  capability dùng chung có trách nhiệm rõ ràng.
- Event chỉ dùng khi cần giảm coupling hoặc xử lý sau transaction; không dùng event để che
  một dependency vòng tròn chưa được thiết kế rõ.
