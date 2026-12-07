# AI Xoá Vật Thể (Android)
Kotlin + ONNX Runtime + Material 3. Model tải ở lần dùng đầu, sau đó chạy offline.

## Model
| Model | Dung lượng | Nguồn / giấy phép |
|---|---|---|
| LaMa fp32 | ~208 MB | huggingface.co/Carve/LaMa-ONNX (Apache-2.0) |
| LaMa int8 nhẹ | ~37 MB | huggingface.co/othytenk/lama-int4-int8 (Apache-2.0), có kiểm SHA-256 |
| LaMa-Dilated | ~174 MB | huggingface.co/qualcomm/LaMa-Dilated (Apache-2.0) |
| MI-GAN 512 | nhỏ | huggingface.co/andraniksargsyan/migan (MIT), có kiểm SHA-256 |
| AOT-GAN | – | huggingface.co/qualcomm/AOT-GAN (CelebA-HQ, dữ liệu phi thương mại) |
| Tuỳ chỉnh | – | Nhập URL https `.onnx`/`.zip` trong app |

Model LaMa-style (LaMa, LaMa-Dilated, AOT-GAN, tuỳ chỉnh) được tự nhận dạng: 2 input ảnh + mask (mask 1 = xoá),
float hoặc uint8, NCHW hoặc NHWC, output 0–1 hoặc 0–255, kích thước lấy từ model.

## Sử dụng
- Cỡ cọ: thanh trượt (dp trên màn hình, zoom càng sâu cọ càng mịn trên ảnh).
- Zoom: chụm 2 ngón (kéo 2 ngón để dịch ảnh); chế độ "Kéo ảnh" để kéo bằng 1 ngón; "Vừa khung" hoặc chạm chip % để reset.

## Build
Push toàn bộ (kể cả .github) lên GitHub → tab Actions → tải artifact AIEraser-debug.
