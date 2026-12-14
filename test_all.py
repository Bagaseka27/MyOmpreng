from ultralytics import YOLO 
 
model = YOLO("runs/detect/train-2/weights/best.pt")
#model = YOLO("C:/Users/LENOVO/runs/detect/train/weights/best.pt")
 
results = model.predict( 
   source="MyOmpreng/test/images", 
   conf=0.25, 
   save=True 
) 
 
metrics = model.val( 
   data="MyOmpreng/data.yaml", 
   split="test" 
) 
 
print("Precision :", metrics.box.mp) 
print("Recall    :", metrics.box.mr) 
print("mAP50     :", metrics.box.map50) 
print("mAP50-95  :", metrics.box.map) 