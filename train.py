from pathlib import Path
from ultralytics import YOLO

model = YOLO("yolo11n.pt")

train_results = model.train(
    data="MyOmpreng/data.yaml",
    epochs=100,
    imgsz=640,
    batch=4
)

best_pt_path = Path(train_results.save_dir) / "weights" / "best.pt"
print("File best.pt baru tersimpan di:", best_pt_path)