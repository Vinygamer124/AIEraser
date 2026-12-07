# AI Xoá Vật Thể (Android)
Kotlin + ONNX Runtime + Material 3. Model tải ở lần dùng đầu, sau đó chạy offline.

## Model
| Model | Dung lượng | Nguồn / giấy phép |
|---|---|---|
| LaMa fp32 | ~208 MB | huggingface.co/Carve/LaMa-ONNX (Apache-2.0) |
| LaMa int8 nhẹ | ~37 MB | huggingface.co/othytenk/lama-int4-int8 (Apache-2.0), có kiểm SHA-256 |
| LaMa fp16 nhẹ (3 bản) | ~103–106 MB | HiggityPiggity/lama-onnx-fp16 (có SHA-256), AUXOUT-TEAM/agit-lama-inpainting (có SHA-256), ipsilondev/lama-onnx; trọng số fp16, tính toán fp32 (Apache-2.0) |
| LaMa 512 fp16 / int8 | 107 / 62 MB | huggingface.co/g-ronimo/lama (Apache-2.0); input 4 kênh, thử nghiệm |
| LaMa OpenCV | ~93 MB | huggingface.co/opencv/inpainting_lama (Apache-2.0), có kiểm SHA-256; chưa kiểm thử trên máy |
| Hayai Nano | ~9 MB | huggingface.co/JustANormalTinkerer/hayai-inpaint-nano (Apache-2.0), siêu nhẹ, hợp xoá chữ/nét nhỏ |
| LaMa-Dilated | ~174 MB | huggingface.co/qualcomm/LaMa-Dilated (Apache-2.0) |
| MI-GAN 512 | nhỏ | huggingface.co/andraniksargsyan/migan (MIT), có kiểm SHA-256 |
| AOT-GAN | – | huggingface.co/qualcomm/AOT-GAN (CelebA-HQ, dữ liệu phi thương mại) |
| Tuỳ chỉnh | – | Nhập URL https `.onnx`/`.zip` trong app |

Model LaMa-style (LaMa, LaMa-Dilated, AOT-GAN, tuỳ chỉnh) được tự nhận dạng: 2 input ảnh + mask (mask 1 = xoá),
float hoặc uint8, NCHW hoặc NHWC, output 0–1 hoặc 0–255, kích thước lấy từ model.

## Sử dụng
- Cỡ cọ: thanh trượt (dp trên màn hình, zoom càng sâu cọ càng mịn trên ảnh).
- Zoom: chụm 2 ngón (kéo 2 ngón để dịch ảnh); chế độ "Kéo ảnh" để kéo bằng 1 ngón; "Vừa khung" hoặc chạm chip % để reset.

## Chữ ký cố định
`app/keystore/aieraser.jks` (alias `aieraser`) được dùng để ký cả debug lẫn release, nên APK từ mọi lần build đều
cài đè lên nhau được. **Giữ file này và mật khẩu trong `app/build.gradle.kts`; mất là không cập nhật đè được nữa.**
Nếu để repo public, ai cũng ký được app giả danh bạn: hãy để repo private, hoặc tạo keystore riêng, lưu vào
GitHub Secrets rồi dùng biến môi trường `KEYSTORE_FILE`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`
(build.gradle ưu tiên các biến này). Lần đầu chuyển từ bản ký bằng key khác, cần gỡ app cũ một lần.

## Build
Push toàn bộ (kể cả .github) lên GitHub → tab Actions → tải artifact AIEraser-release.
