# Chạy local và tự tạo bảng

## 1. Quyết định hiện tại

Trong giai đoạn chạy local của MVP, dự án vẫn giữ Liquibase trong dependency nhưng tắt mặc định. Hibernate
là nguồn tạo/cập nhật bảng từ JPA entity với cấu hình:

```yaml
spring.liquibase.enabled: ${LIQUIBASE_ENABLED:false}
spring.jpa.hibernate.ddl-auto: ${JPA_DDL_AUTO:update}
```

Không xóa Liquibase khỏi dự án. Đây chỉ là cấu hình bỏ qua migration khi phát triển local. Hibernate chỉ tạo
bảng bên trong schema đã tồn tại, không tạo database/schema MySQL. Khi chuyển sang migration có kiểm soát,
đặt `LIQUIBASE_ENABLED=true`, bổ sung changelog phù hợp và đổi `JPA_DDL_AUTO=validate`.

## 2. Thành phần cần có

- Java 21 và Maven.
- MySQL đang chạy, có schema `ptit_meeting` hoặc schema được khai báo trong `DB_URL`.
- Redis khi kiểm tra login, refresh token hoặc logout. Redis không cần để mở Swagger hay khởi động ứng dụng,
  nhưng auth runtime hiện dùng Redis để rate limit và lưu refresh token.
- LiveKit chỉ cần khi kiểm tra endpoint join thật. Có thể giữ `LIVEKIT_ENABLED=false` để kiểm tra CRUD room và
  vòng đời session.
- MinIO/Silo cần khi kiểm tra ghi hình. Trình duyệt của giảng viên ghi màn hình và tải trực tiếp từng
  multipart lên bucket; backend chỉ cấp presigned URL và không nhận byte video.

Không bắt buộc Docker. MySQL/Redis có thể chạy trực tiếp trên máy; LiveKit có thể dùng LiveKit Cloud.

## 3. Biến môi trường

Sao chép `.env.example` thành `.env`, sau đó điền thông tin local. `application.yml` tự nạp file `.env` ở
thư mục gốc nếu file tồn tại. `.env` đã bị loại khỏi Git để không commit secret.

Các biến tối thiểu để khởi động với MySQL:

```properties
DB_URL=jdbc:mysql://localhost:3306/ptit_meeting?useSSL=false&serverTimezone=Asia/Ho_Chi_Minh&allowPublicKeyRetrieval=true&characterEncoding=UTF-8
DB_USERNAME=root
DB_PASSWORD=your-password
DB_POOL_SIZE=30
JPA_DDL_AUTO=update
LIQUIBASE_ENABLED=false
JWT_SECRET_KEY=replace-with-a-random-secret-at-least-32-bytes
```

Nếu schema chưa có, tạo một lần:

```sql
CREATE DATABASE ptit_meeting
  CHARACTER SET utf8mb4
  COLLATE utf8mb4_unicode_ci;
```

### Tối ưu truy cập dữ liệu và join

- HikariCP đọc `DB_POOL_SIZE`, mặc định 30 kết nối. Có thể đặt lại 10 theo cấu hình máy/MySQL.
- `/api/v1/auth/me`, `/api/v1/notifications/unread-count` và
  `/api/v1/student/timetable/semesters` dùng Redis read-through cache theo user ID, TTL 30 giây.
  Chỉ cache DTO, không cache entity, token hoặc kết quả phân quyền. Cache ghi/xóa sau commit;
  cập nhật hồ sơ/mật khẩu, đọc/phát hành/thu hồi thông báo, thay đổi học kỳ/ghi danh/import
  đều xóa cache liên quan. Phát thông báo xóa unread-count của người nhận trước khi phát SSE.
  Redis lỗi thì các API này đọc DB như trước, lỗi cache không làm thất bại transaction đã commit.
- `join` chỉ giữ transaction trong phần kiểm tra DB và tạo dữ liệu cấp quyền; không giữ kết nối
  DB trong lúc chờ LiveKit. Transaction này vẫn cho phép ghi vì `getSetting` có thể khởi tạo hoặc
  chuẩn hóa setting của phòng cũ; ép `readOnly=true` sẽ thay đổi nghiệp vụ hiện có.
- Snapshot sức chứa nằm ở `meeting:presence:v1:<sessionId>`, hết hạn sau 60 giây (không gia hạn
  khi đọc). Khi thiếu cache, một luồng trên node gọi `ensureRoom` và `listParticipants` để nạp lại,
  loại AI worker hợp lệ khỏi sĩ số. Các lượt join tiếp theo kiểm tra số lượng/identity bằng Lua.
  Webhook đã xác minh cập nhật nguyên tử theo identity/SID: gửi lại không đếm trùng, leave của
  kết nối cũ không xóa kết nối mới, leave đến trước join ngăn khôi phục SID đã rời. Revision
  ngăn snapshot ghi đè webhook đến trong lúc gọi LiveKit. `room_finished` và cleanup xóa snapshot.
  Redis lỗi hoặc snapshot báo đầy thì kiểm tra trực tiếp LiveKit như trước, tránh từ chối nhầm
  khi mất/chậm webhook leave. Admission, giới hạn LiveKit và đối soát
  quyền hiện tại vẫn quyết định cuối cùng; cache không giữ chỗ khi cấp token.

## 4. Khởi động hạ tầng Meeting bằng Docker Compose

MySQL tiếp tục chạy trực tiếp trên máy. `compose.yml` quản lý Redis, LiveKit và MinIO/Silo.

Đảm bảo `.env` có cùng API key/secret mà backend và LiveKit sẽ sử dụng:

```properties
REDIS_HOST=localhost
REDIS_PORT=6379
REDIS_PASSWORD=

LIVEKIT_ENABLED=true
LIVEKIT_API_URL=http://localhost:7880
LIVEKIT_WS_URL=ws://localhost:7880
LIVEKIT_API_KEY=localdevkey
LIVEKIT_API_SECRET=replace-with-a-random-local-livekit-secret
LIVEKIT_JOIN_TOKEN_TTL_MS=600000
LIVEKIT_WEBHOOK_URL=http://host.docker.internal:8080/api/v1/integrations/livekit/webhook

RECORDING_ENABLED=true
RECORDING_CLEANUP_INTERVAL_MS=120000
RECORDING_STALE_UPLOAD_TIMEOUT_MS=900000
RECORDING_UPLOAD_PART_URL_TTL_MS=900000
RECORDING_STORAGE_BUCKET=meeting-recordings
RECORDING_STORAGE_REGION=us-east-1
RECORDING_STORAGE_PUBLIC_BASE_URL=http://localhost:9000
RECORDING_STORAGE_ENDPOINT=http://localhost:9000
RECORDING_STORAGE_ACCESS_KEY=ptitrecording
RECORDING_STORAGE_SECRET_KEY=replace-with-a-random-local-storage-secret
RECORDING_STORAGE_FORCE_PATH_STYLE=true
RECORDING_STORAGE_CORS_ALLOWED_ORIGIN=http://localhost:3000
```

`LIVEKIT_WEBHOOK_URL` là URL mà container LiveKit dùng để gọi ngược về backend chạy trên máy host.
Với Docker Desktop, giữ `host.docker.internal`; nếu backend chạy ở máy khác thì thay bằng địa chỉ mà
container LiveKit có thể truy cập. Backend phải đang chạy để nhận webhook kết nối và attendance. URL
recording là public-read và không hết hạn; bất kỳ ai có URL đều có thể đọc object tương ứng.

Khởi động hạ tầng:

```powershell
docker compose up -d
docker compose ps
```

Theo dõi log nếu cần:

```powershell
docker compose logs -f redis livekit minio
```

Các endpoint/port local:

- Redis: `localhost:6379`.
- LiveKit API và WebSocket: `http://localhost:7880` / `ws://localhost:7880`.
- LiveKit WebRTC TCP: `localhost:7881`.
- LiveKit WebRTC UDP mux: `localhost:7882/udp`.
- LiveKit webhook receiver: `POST /api/v1/integrations/livekit/webhook` trên backend.
- MinIO API/public recording: `http://localhost:9000`.
- MinIO Console: `http://localhost:9001`.

Compose chỉ bind vào `127.0.0.1`, phù hợp frontend và backend chạy trên cùng máy. Muốn thiết bị khác trong LAN
kết nối thì phải thay bind address và `rtc.node_ip` bằng IP LAN của máy, đồng thời mở Windows Firewall.

Dừng container nhưng giữ dữ liệu Redis và recording:

```powershell
docker compose down
```

Không dùng `docker compose down -v` nếu muốn giữ dữ liệu Redis và recording vì tùy chọn `-v` xóa
cả `redis_data` và `minio_data`.

## 5. Khởi động backend

```powershell
mvn spring-boot:run
```

Lần khởi động đầu tiên với `JPA_DDL_AUTO=update`, Hibernate tạo các bảng và index được khai báo trong entity.
Các lần sau Hibernate đối chiếu schema và áp dụng thay đổi có thể suy ra. Chế độ này không chủ động tạo lại toàn
bộ schema như `create`/`create-drop`, nhưng vẫn chỉ nên dùng cho local vì thay đổi cột phức tạp có thể có rủi ro.

## 6. Swagger

Sau khi ứng dụng chạy:

- Swagger UI: `http://localhost:8080/swagger-ui.html`
- OpenAPI JSON: `http://localhost:8080/v3/api-docs`

Để gọi API meeting:

1. Gọi `POST /api/v1/auth/login` để lấy access token. Database trống cần có user hợp lệ trước hoặc phải cấu
   hình đăng nhập Microsoft.
2. Nhấn **Authorize** trên Swagger.
3. Dán access token. Swagger tự gửi header `Authorization: Bearer <token>`.

## 7. Giới hạn của Hibernate update

`ddl-auto=update` phù hợp thử nghiệm local nhưng không thay thế migration production: nó không quản lý lịch sử
schema, rollback hoặc các chuyển đổi dữ liệu phức tạp. Không dùng `create` hoặc `create-drop` với database có
dữ liệu cần giữ vì các chế độ đó có thể làm mất bảng/dữ liệu.

Nếu `meeting_recordings` đã được tạo theo contract Egress cũ, chạy một lần
`src/main/resources/db/sql/migrate_meeting_recording_browser_upload.sql`. Database mới không cần chạy file
này vì Hibernate tạo bảng trực tiếp từ entity hiện tại.

## 8. LiveKit media subscriptions và lượt trình chiếu

Frontend kết nối với `autoSubscribe: false`, chỉ nhận các camera có ô đang hiển thị.
Camera dùng simulcast, capture tối đa 720p/15fps; micro dùng Opus speech 24 Kbps với
DTX/RED. Các micro được phép publish vẫn được nhận độc lập với số ô camera; thay đổi
này không thêm workflow duyệt nhóm micro hoặc tự cắt audio theo người đang hiển thị.

Token join không cấp quyền publish `screen_share`/`screen_share_audio` mặc định.
`canShareScreen` trong join response và participant metadata biểu diễn quyền **xin lượt**.
Sau khi người dùng chọn nguồn capture, frontend gọi
`POST /api/v1/meeting-runtime-sessions/{id}/screen-share?participantSid={sid}`.
Service kiểm tra membership, ban, trạng thái phiên, setting và connection SID hiện tại,
khóa bản ghi phiên bằng pessimistic write rồi kiểm tra quyền publish hiện tại trên LiveKit.
Chỉ một connection được cấp screen sources; request tranh lượt nhận
`error.meeting.screen-share.busy`. Frontend chờ sự kiện quyền rồi mới publish track.

Khi dừng hoặc publish thất bại, frontend gọi `DELETE` cùng đường dẫn/query để thu hồi
screen sources. SID ngăn cleanup của kết nối cũ ảnh hưởng kết nối mới. Khi connection
rời hẳn LiveKit, quyền gắn với connection biến mất. Admission và reconciliation cũng
giữ tối đa một người có screen sources. Không thêm bảng, field DB, Redis lock hay heartbeat.
Triển khai BE/FE cùng nhau và vào lại phòng để nhận token mới; không cần migration DB.

Ngoại lệ kiểm tra cho thay đổi này theo yêu cầu người dùng: không tạo/chạy test, không
chạy Docker; dùng Maven compile bỏ test và các kiểm tra format/type/build frontend tại máy local.

## 9. Kết thúc phiên học và dọn phòng

`POST /api/v1/meeting-runtime-sessions/{id}/end` dành cho OWNER/HOST, kết thúc phiên
ACTIVE và có thể gọi lại khi đã ENDED. Start/end/cancel khóa bản ghi phiên để tránh
tranh chấp với nhau và với lượt quét quá hạn. Phiên SCHEDULED quá giờ không được bắt
đầu; phiên ACTIVE được vào lại, trình chiếu và ghi hình trong thời gian dạy thêm.

Một scheduler chạy lượt đầu khi được khởi động, sau đó nghỉ 30 giây sau khi lượt trước
hoàn thành. Không gọi thêm bằng ApplicationReadyEvent. Scheduler dọn phiên chờ quá
giờ thành CANCELLED, thử lại cleanup và đồng bộ các phiên LIVE. Mỗi phòng LIVE lấy
một danh sách LiveKit dùng chung cho đồng bộ quyền và kiểm tra dạy thêm; không thêm
lượt gọi LiveKit riêng cho mỗi sinh viên hoặc scheduler thứ hai. Call timeout SDK là
10 giây. Lỗi lấy danh sách không được xem là phòng trống và không quyết định kết thúc.

Từ scheduled_end, nếu không còn người trong phòng thì kết thúc ngay ở lượt quét
phát hiện phòng trống. Nếu còn người thì giữ ACTIVE tối đa đến scheduled_end + 30
phút, không phụ thuộc vai trò hay sự có mặt của giảng viên/OWNER/HOST. Mốc 30 phút
tính từ giờ kết thúc theo lịch, không reset khi có người vào lại. Ví dụ lịch hết
10:00: phòng trống lúc 10:05 thì kết thúc ở lượt quét kế tiếp; còn người liên tục
thì kết thúc ở lượt quét từ 10:30. Bot AI được xác thực qua AiWorkerAuthorizationService
không được tính là người và không giữ phiên mở khi mọi người đã rời phòng.
Trước scheduled_end không tự kết thúc vì phòng trống. Cả kết thúc thủ công và tự
động đều ghi actual_end bằng thời điểm kết thúc thực tế, không ghi đè scheduled_end.

Không còn service theo dõi host, khoảng đệm reconnect, Lua hoặc key Redis hiện diện.
Các key hiện diện cũ tự hết TTL 24 giờ, không cần migration hay quét xóa Redis.
Đồng bộ quyền LiveKit vẫn tiếp tục bằng cùng danh sách participant nếu xét dạy thêm
lỗi. Kiểm tra version và khóa lại phiên trước khi đổi trạng thái. Việc lấy danh sách
LiveKit diễn ra trước transaction kiểm tra dạy thêm, không giữ khóa phiên khi chờ mạng.

`meeting_sessions.cleanup_pending` lưu công việc dọn còn dang dở, không
trả trường này qua DTO. Chuyển ENDED và đánh dấu pending trong cùng transaction.
Sau commit, service xóa phòng LiveKit trước, dừng AI realtime rồi dọn chat/giơ tay;
chỉ bỏ cờ sau khi tất cả thành công. Lỗi được log và lượt quét sau thử
lại. LiveKit trả 404 được xem là đã xóa. Các bước có thể chạy lại sau crash, không
xóa điểm danh hoặc bản ghi.
Webhook người vào phiên ENDED bằng token cũ đánh dấu pending và kích hoạt lại dọn
phòng sau commit; không xem DeleteRoom là thu hồi token self-hosted.

Cleanup giữ khóa phiên trong lúc dọn để tuần tự hóa với webhook admission muộn:
lượt dọn cũ không được xóa cờ pending của một yêu cầu dọn mới. Đây là lựa chọn giữ
tính đúng đắn của retry; không đưa các lời gọi cleanup ra ngoài khóa nếu chưa có
cơ chế nhận biết từng lượt dọn. Việc lấy danh sách LiveKit để xét dạy thêm vẫn ở ngoài khóa.

Local `ddl-auto=update` tự thêm cột/index khi backend khởi động. Môi trường quản lý
schema thủ công chạy một lần `src/main/resources/db/sql/migrate_meeting_session_cleanup.sql`
trước khi triển khai; script cũng đánh dấu các phiên ENDED cũ để dọn lại. Không chạy
script thêm cột sau khi Hibernate đã tự thêm cùng cột/index. Hibernate chỉ cập nhật
schema, không tự chạy câu UPDATE đánh dấu phiên ENDED cũ; nếu cần dọn các phiên này
thì chạy riêng câu UPDATE trong script. Quy tắc dạy thêm không cần thêm cột hoặc
migration. Nếu DB đã có cột mốc vắng từ bản triển khai trước,
cột đó không còn được mapping/sử dụng; Hibernate update không tự xóa cột cũ.
Không thêm field kỹ thuật vào DTO.

FE OWNER/HOST có lựa chọn Rời phòng hoặc Kết thúc cho tất cả, dùng API end hiện có.
Kết thúc thủ công đợi upload bản ghi trên máy người bấm; các máy ghi khác hoàn tất
upload khi disconnect/unmount, API upload/complete vẫn cho phép sau ENDED với đúng
chủ bản ghi và quyền hiện hành. Đã bỏ polling trong phòng sau giờ kết thúc: client
đang họp dựa vào LiveKit disconnect rồi refetch
trạng thái, không polling mỗi 5 giây trong suốt thời gian dạy thêm. Focus refresh và
kiểm tra phiên khi vào lại vẫn dùng API hiện có. Terminal status xóa marker reload.
Link vào lớp trên TKB vẫn hiện nếu session LIVE dù đã qua giờ dự kiến.

TKB tạo/cập nhật entity session dùng chung qua luồng import hiện có. Field
`scheduleOccurrenceId` trên entity/response được giữ để tương thích dữ liệu và API.
API ban lưu lệnh cấm, loại participant sau commit, chặn token mới bằng
`requireNotBanned`, và kiểm tra lại token cũ qua webhook admission cùng đối soát
định kỳ. Ban chỉ áp dụng cho runtime session được chỉ định.
Kiểm tra lớp ACTIVE và giảng viên được gộp trong một truy vấn khi phân quyền thành viên;
vẫn kiểm tra ghi danh, ban và trạng thái tài khoản theo quyền hiện hành.
Theo yêu cầu không bổ sung lại test; đợt clean kiểm tra bằng Maven compile bỏ test,
rà soát call site và khởi động ứng dụng với H2 để xác nhận khởi tạo JPA/repository.
Các kiểm tra này không xác nhận kết nối LiveKit/Redis thực tế.

## 10. Sự kiện dành cho người dùng đã đăng nhập

Sự kiện là phòng `EVENT` với các phiên `MeetingSession` hiện có, không có phòng chờ,
bảng/cột DB mới, đăng ký trước hoặc tài khoản khách. Backend kiểm tra tài khoản
ACTIVE trong DB khi liệt kê/truy cập sự kiện, kể cả khi JWT được cấp trước lúc khóa
tài khoản.

Luồng API:

1. STAFF/ADMIN tạo phòng qua `POST /api/v1/meeting-rooms` với `roomType: "EVENT"`.
   Kiểm tra vai trò hệ thống nằm trong service, dùng quyền hiện hành từ UserService.
   Quy tắc tạo CLASS/MEETING không thay đổi trong phạm vi này.
2. OWNER/HOST tạo phiên qua `POST /api/v1/meeting-rooms/{roomId}/runtime-sessions`
   và bắt đầu bằng `POST /api/v1/meeting-runtime-sessions/{id}/start`.
3. Mọi người dùng hợp lệ đã đăng nhập xem danh sách phòng sự kiện ACTIVE qua
   `GET /api/v1/meeting-rooms/events`, mới nhất trước; response dùng lại
   `BaseResponse<List<MeetingRoomResponse>>`. Dùng API chi tiết phòng và danh sách
   phiên hiện có để đọc lịch và trạng thái từng phiên.
4. Vào phiên ACTIVE qua `POST /api/v1/meeting-runtime-sessions/{id}/join`,
   nhận token LiveKit ngay sau khi vượt qua kiểm tra giờ vào, sức chứa và ban.

Vai trò thành viên ENROLLED hiện có được giữ nguyên, gồm OWNER/HOST/PARTICIPANT/VIEWER.
Người chưa là thành viên hoặc đã DROPPED được truy cập sự kiện ACTIVE với vai trò
VIEWER: được xem/nghe/chat, chưa có quyền phát micro/camera/chia sẻ màn hình. Vai trò
DROPPED không được khôi phục; muốn chặn người dùng trong một phiên phải dùng ban.
Không ghi enrollment khi xem/vào sự kiện và không tự thêm sự kiện vào `/my`.
Người không phải thành viên không được truy cập phòng EVENT đã ARCHIVED.

Quyền tham gia dùng chung cho join, webhook admission, đối soát LiveKit, chat,
giơ tay, xem bản ghi và trạng thái AI. Quyền điều hành, ghi hình, điểm danh và
quản lý thành viên vẫn dành cho các vai trò được gán theo quy tắc hiện có;
ADMIN/STAFF không tự trở thành chủ trì của sự kiện người khác tạo.
Chủ trì có thể kick/ban/unban người tham gia dù họ không có enrollment.
Giới hạn hiện hành vẫn là tối đa 100 người/phòng.

Các file test sự kiện đã được xóa theo yêu cầu người dùng, không khôi phục trong
thay đổi quyền phát biểu. Chạy `mvn test` cho bộ test hiện có và kiểm tra hành vi
quyền phát biểu bằng harness tạm trong `target`, dùng LiveKit/Redis được mock.
Các kiểm tra này không xác nhận media hoặc kết nối LiveKit/Redis thực tế.

## 11. Quyền phát biểu tạm thời trong sự kiện

Chỉ OWNER/HOST của phòng được cấp/thu hồi quyền dùng mic/camera cho khán giả VIEWER:

| Method | API | Hành vi |
|---|---|---|
| PUT | `/api/v1/meeting-runtime-sessions/{id}/participants/{userId}/speaking-permission?participantSid={sid}` | Cho kết nối hiện tại dùng mic/camera theo setting phòng |
| DELETE | Cùng URL/query như PUT | Thu hồi cả quyền mic/camera của kết nối đó |

Response dùng `BaseResponse<Void>`. Không thêm DTO, service, endpoint tự kết thúc
phát biểu phía sinh viên hoặc dữ liệu DB mới. Logic nằm trong MeetingJoinService,
dùng chung hàm dựng grant, tìm đúng connection và cập nhật quyền với luồng trình chiếu.

Backend kiểm tra EVENT/phiên ACTIVE, quyền chủ trì, trạng thái tài khoản, ban của
cả chủ trì và người nhận quyền, cùng identity/SID đang kết nối. API từ chối
CLASS/MEETING và target OWNER/HOST/PARTICIPANT; vai trò được gán cố định tiếp tục
dùng quyền media hiện có, không bị thao tác phát biểu tạm thời thay đổi.
Không cần giơ tay trước để chủ trì mời phát biểu. VIEWER được giơ/hạ tay trong EVENT;
hạ tay và tắt thiết bị không tự thu hồi quyền. Chủ trì chủ động bấm thu hồi.

Ít nhất một setting `participantMicEnabled`/`participantCameraEnabled` phải bật để cấp.
Cùng một lượt cấp cho phép microphone/camera theo từng setting; thu hồi khóa cả hai.
Khán giả vẫn là VIEWER, không có quyền trình chiếu hoặc điều hành.
Client đọc marker để hiện Cấp phép/Thu hồi, theo dõi quyền LiveKit để hiện nút mic/cam
và để người dùng tự bật thiết bị sau khi được cấp; không tự bật mic/camera.
Lấy `participantSid` từ participant LiveKit có identity `user-{userId}` hiện tại.
Không tạo lượt phát biểu tự hết hạn theo thời gian hoặc khoảng im lặng.

Quyền tạm lưu trong participant metadata LiveKit dưới `eventSpeakingSid`, gắn
với SID và runtime session hiện tại. Token tạo qua API join không chứa quyền tạm.
Client không có quyền sửa metadata; admission/reconciliation bỏ quyền khi SID hoặc
session không khớp, khi tài khoản bị khóa/ban hoặc khi cả hai setting media bị tắt.
SID mới phải được chủ trì cấp lại; reconnect giữ nguyên SID vẫn thuộc cùng kết nối.
Khi thu hồi, backend xóa marker và cả quyền publish microphone/camera. Bật lại setting
không khôi phục lượt đã bị thu hồi. Không đổi enrollment hoặc vai trò thành viên.

API cấp/thu hồi, admission và đối soát EVENT cùng giữ khóa bản ghi phiên khi đọc
snapshot/cập nhật LiveKit. Mỗi lượt đối soát EVENT lấy một snapshot mới dưới khóa,
sau đó dùng lại snapshot ấy để xét dạy thêm ngoài transaction. Cách này ngăn lượt
đối soát dùng snapshot trước lúc thu hồi để cấp lại quyền phát biểu. CLASS/MEETING tiếp tục
lấy snapshot ngoài khóa như mục 9. Lỗi LiveKit không được xem là phòng trống;
backend trả lỗi provider hoặc thử lại ở lượt đối soát sau.

Thu hồi `CanPublish` khiến LiveKit tự unpublish các track đang phát, theo
[Participant management](https://docs.livekit.io/intro/basics/rooms-participants-tracks/participants/).
LiveKit self-hosted không tự vô hiệu hóa token cũ khi cập nhật quyền; marker SID
được kiểm tra lại qua admission/reconciliation để loại quyền từ token đã refresh
của kết nối cũ. Đây là kiểm tra sau kết nối, không phải thu hồi JWT trên LiveKit;
xem [Tokens and grants](https://docs.livekit.io/frontends/reference/tokens-grants/).
