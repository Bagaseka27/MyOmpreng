from ultralytics import YOLO

model = YOLO("best.pt")
onnx_path = model.export(format="onnx", imgsz=640)
print("ONNX tersimpan di:", onnx_path)