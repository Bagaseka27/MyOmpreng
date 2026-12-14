from ultralytics import YOLO

model = YOLO("runs/detect/train-2/weights/best.pt")
onnx_path = model.export(format="onnx", imgsz=640)
print("ONNX tersimpan di:", onnx_path)