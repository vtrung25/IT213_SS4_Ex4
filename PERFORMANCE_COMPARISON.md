# So Sánh Hiệu Năng & Tài Nguyên: Spring WebFlux vs Spring Web MVC khi Streaming LLM

Khi tích hợp các Mô hình Ngôn ngữ Lớn (LLM), việc xử lý phản hồi mất rất nhiều thời gian (độ trễ cao từ vài giây đến hàng chục giây). Dưới đây là phân tích chi tiết về hiệu năng và quản lý Thread Pool giữa hai kiến trúc **Spring Web MVC (Blocking)** và **Spring WebFlux (Non-blocking)** khi truyền luồng dữ liệu (Streaming tokens).

---

## 1. Cơ Chế Quản Lý Thread Pool và Sử Dụng Tài Nguyên

### 1.1. Spring Web MVC (Tomcat Thread-Per-Request)
* **Mô hình hoạt động:** Mỗi yêu cầu HTTP gửi đến ứng dụng sẽ được gán cố định cho một Thread trong Thread Pool của Tomcat (mặc định tối đa 200 threads). Thread này sẽ chịu trách nhiệm xử lý từ đầu đến cuối yêu cầu đó.
* **Tình trạng khi tích hợp LLM:** 
  1. Yêu cầu HTTP đi vào -> Thread 1 được cấp phát.
  2. Thread 1 gọi LLM API và **đứng chờ (blocked)** phản hồi từ mô hình.
  3. Trong suốt thời gian LLM sinh từ (ví dụ: 5 giây), Thread 1 bị khóa, không thể làm gì khác và tiêu thụ khoảng 1MB bộ nhớ stack.
* **Hậu quả (Thread Exhaustion):** Nếu có 200 yêu cầu đồng thời gọi LLM, toàn bộ 200 threads của Tomcat sẽ bị nghẽn. Người dùng thứ 201 truy cập vào ứng dụng (kể cả chỉ xem trang chủ tĩnh) cũng sẽ bị xếp hàng chờ hoặc nhận lỗi `503 Service Unavailable` vì Tomcat không còn thread nào rảnh.

### 1.2. Spring WebFlux (Netty Event Loop)
* **Mô hình hoạt động:** Sử Dụng máy chủ Netty chạy trên mô hình **Event Loop**. Số lượng Thread xử lý rất nhỏ và cố định (thường bằng số nhân CPU, ví dụ: 8 hoặc 16 threads).
* **Tình trạng khi tích hợp LLM:**
  1. Yêu cầu HTTP đi vào -> Một Event Loop Thread tiếp nhận, gửi yêu cầu tới LLM Client và **ngay lập tức được giải phóng** để tiếp nhận yêu cầu mới mà không đứng đợi.
  2. Khi LLM trả về một token (data chunk), một tín hiệu sự kiện (reactive event) được kích hoạt.
  3. Một Event Loop Thread rảnh sẽ nhận sự kiện, đẩy token đó xuống kênh truyền HTTP (SSE) tới client rồi lại quay lại làm việc khác.
* **Ưu điểm vượt trội:** Với chỉ 8 threads, WebFlux có thể duy trì kết nối đồng thời với hàng nghìn user đang nhận stream từ AI mà không sợ hết thread hay cạn kiệt tài nguyên hệ thống.

---

## 2. So Sánh Kiến Trúc Streaming Tokens

| Tiêu chí | Spring Web MVC (`SseEmitter` / `ResponseBodyEmitter`) | Spring WebFlux (`Flux<ServerSentEvent>`) |
| :--- | :--- | :--- |
| **Máy chủ Web mặc định** | Apache Tomcat | Eclipse Jetty / Netty |
| **Kiến trúc luồng** | Đồng bộ, chặn luồng (Blocking & Synchronous) | Không đồng bộ, phản ứng (Asynchronous & Non-blocking) |
| **Hệ thống Thread** | Tiêu tốn Thread (Thread Starvation) | Tối ưu hóa Thread tuyệt đối (Thread Reuse) |
| **Mức tiêu thụ Memory** | Cao (Do giữ nhiều Stack Thread) | Cực kỳ thấp (Chỉ duy trì mô tả trạng thái phản ứng) |
| **Bảo vệ Hệ thống** | Kém. Dễ bị tấn công từ chối dịch vụ (DDoS) vô ý do thời gian LLM phản hồi lâu. | Cao. Khả năng chịu tải cực lớn khi số lượng request đồng thời tăng vọt. |

---

## 3. Khuyến Nghị Sử Dụng

1. **Chọn Spring Web MVC khi:**
   * Hệ thống hiện tại đã chạy trên nền MVC và lượng truy cập đồng thời vào các tính năng AI không quá cao.
   * Hệ thống kết nối với các thư viện cũ chỉ hỗ trợ blocking JDBC, JPA/Hibernate đồng bộ (mặc dù vẫn có thể kết hợp nhưng cấu hình sẽ phức tạp).
2. **Chọn Spring WebFlux khi:**
   * Xây dựng các cổng API Gateway, Aggregator hoặc ứng dụng AI Chatbot thời gian thực cần phục vụ số lượng lớn tài xế/người dùng đồng thời.
   * Cần truyền phát dữ liệu dạng SSE hoặc WebSocket liên tục mà không làm ảnh hưởng tới các dịch vụ khác.
   * Muốn tối ưu hóa chi phí phần cứng Cloud (cần ít RAM và CPU hơn để phục vụ cùng một lượng người dùng).
