from ultralytics import YOLO

model = YOLO("yolo11n.pt")
"""
model.train(
    data="MyOmpreng/data.yaml",
    epochs=100,
    imgsz=640,
    batch=4
)
"""
# Muat bobot terbaik hasil training sebelum validasi
best_model = YOLO(r"C:\Users\LENOVO\runs\detect\train\weights\best.pt")
metrics = best_model.val(data="MyOmpreng/data.yaml")

print("Precision :", metrics.box.mp)
print("Recall    :", metrics.box.mr)
print("mAP50     :", metrics.box.map50)
print("mAP50-95  :", metrics.box.map)