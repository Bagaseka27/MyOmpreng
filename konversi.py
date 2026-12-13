import shutil
import subprocess
import tensorflow as tf

onnx_file = "best.onnx"
saved_model_dir = "best_saved_model"

KELAS = [
    "Anggur", "Ayam", "Daging", "Edamame", "Ikan", "Jagung", "Jeruk",
    "Kacang-kacangan", "Kelengkeng", "Kentang", "Kiwi", "Melon", "Mie",
    "Nasi", "Pepaya", "Pisang", "Rambutan", "Roti", "Salak", "Sayur",
    "Semangka", "Strawberry", "Susu", "Tahu", "Telur", "Tempe"
]

# 1. Konversi ONNX ke TFLite (float32 & float16) via onnx2tf
subprocess.run(
    ["onnx2tf", "-i", onnx_file, "-o", saved_model_dir, "-osd"],
    check=True
)

# 2. Salin file .tflite hasil onnx2tf menjadi model.tflite
sumber_tflite = r"best_saved_model\best_float16.tflite"
shutil.copyfile(sumber_tflite, "model.tflite")

# 3. Tulis labels.txt dari daftar KELAS (bukan saved_model_dir.names)
with open("labels.txt", "w", encoding="utf-8") as f:
    f.write("\n".join(KELAS) + "\n")

# 4. Periksa bentuk input dan output tensor model.tflite
interp = tf.lite.Interpreter(model_path="model.tflite")
interp.allocate_tensors()
print("Input shape :", interp.get_input_details()[0]["shape"])
print("Input dtype :", interp.get_input_details()[0]["dtype"])
print("Output shape:", interp.get_output_details()[0]["shape"])