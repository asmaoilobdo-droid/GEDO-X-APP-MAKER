import express from "express";
import multer from "multer";

const app = express();
const PORT = process.env.PORT || 3000;

app.use(express.json());

const upload = multer({
  storage: multer.memoryStorage(),
  limits: {
    fileSize: 50 * 1024 * 1024,
    files: 20
  }
});

app.get("/", (req, res) => {
  res.json({
    name: "GEDO X APP MAKER",
    status: "online",
    engine: "APK Build Server"
  });
});

app.get("/api/health", (req, res) => {
  res.json({
    status: "ok",
    service: "GEDO X",
    message: "Build server is ready"
  });
});

app.post("/api/upload", upload.array("files", 20), (req, res) => {
  if (!req.files || req.files.length === 0) {
    return res.status(400).json({
      error: "No files uploaded"
    });
  }

  res.json({
    success: true,
    count: req.files.length,
    files: req.files.map(file => ({
      name: file.originalname,
      size: file.size
    })),
    message: "Files received successfully"
  });
});

app.listen(PORT, "0.0.0.0", () => {
  console.log(`GEDO X server running on port ${PORT}`);
});
