import express from "express";
import multer from "multer";
import dotenv from "dotenv";
import JSZip from "jszip";
import { Octokit } from "@octokit/rest";
import { Readable } from "node:stream";
import crypto from "node:crypto";

dotenv.config({
  path: `${process.env.HOME}/.config/gedo-x/.env`
});

const app = express();
const PORT = process.env.PORT || 3000;

const OWNER = process.env.GITHUB_OWNER;
const REPO = process.env.GITHUB_REPO;
const TOKEN = process.env.GITHUB_TOKEN;

if (!TOKEN || !OWNER || !REPO) {
  throw new Error("GitHub environment configuration is incomplete");
}

const github = new Octokit({ auth: TOKEN });

const upload = multer({
  storage: multer.memoryStorage(),
  limits: {
    fileSize: 50 * 1024 * 1024,
    files: 20
  }
});

app.use(express.json());

app.get("/", (req, res) => {
  res.json({
    name: "GEDO X APP MAKER",
    status: "online",
    engine: "GitHub Actions APK Builder"
  });
});

app.get("/api/health", (req, res) => {
  res.json({
    status: "ok",
    service: "GEDO X",
    github: "connected"
  });
});

async function makeZip(files) {
  if (files.length === 1 &&
      files[0].originalname.toLowerCase().endsWith(".zip")) {
    return files[0].buffer;
  }

  const zip = new JSZip();

  for (const file of files) {
    const name = file.originalname.replace(/\\\\/g, "/");

    if (
      name.startsWith("/") ||
      name.split("/").some(part => part === "..") ||
      !name
    ) {
      throw new Error("Invalid file path");
    }

    zip.file(name, file.buffer);
  }

  return await zip.generateAsync({
    type: "nodebuffer",
    compression: "DEFLATE",
    compressionOptions: { level: 6 }
  });
}

app.post("/api/build", upload.array("files", 20), async (req, res) => {
  try {
    if (!req.files?.length) {
      return res.status(400).json({
        success: false,
        error: "No files uploaded"
      });
    }

    const totalSize = req.files.reduce((sum, file) => sum + file.size, 0);

    if (totalSize > 50 * 1024 * 1024) {
      return res.status(413).json({
        success: false,
        error: "Total upload size exceeds 50 MB"
      });
    }

    const zip = await makeZip(req.files);

    const { data: repository } = await github.rest.repos.get({
      owner: OWNER,
      repo: REPO
    });

    const baseBranch = repository.default_branch;

    const { data: base } = await github.rest.repos.getBranch({
      owner: OWNER,
      repo: REPO,
      branch: baseBranch
    });

    const branch =
      `build-${Date.now()}-${crypto.randomBytes(3).toString("hex")}`;

    await github.rest.git.createRef({
      owner: OWNER,
      repo: REPO,
      ref: `refs/heads/${branch}`,
      sha: base.commit.sha
    });

    await github.rest.repos.createOrUpdateFileContents({
      owner: OWNER,
      repo: REPO,
      path: "incoming/project.zip",
      message: "Upload user project for APK build",
      content: zip.toString("base64"),
      branch
    });

    await github.rest.actions.createWorkflowDispatch({
      owner: OWNER,
      repo: REPO,
      workflow_id: "build.yml",
      ref: branch
    });

    res.status(202).json({
      success: true,
      message: "Project uploaded. APK build started.",
      branch,
      statusUrl: `/api/build/${branch}`
    });

  } catch (error) {
    console.error("BUILD ERROR:", error.message);

    res.status(500).json({
      success: false,
      error: error.message
    });
  }
});

app.get("/api/build/:branch", async (req, res) => {
  try {
    const { branch } = req.params;

    if (!/^build-[a-zA-Z0-9-]+$/.test(branch)) {
      return res.status(400).json({ error: "Invalid build ID" });
    }

    const { data } = await github.rest.actions.listWorkflowRunsForRepo({
      owner: OWNER,
      repo: REPO,
      branch,
      per_page: 10
    });

    const run = data.workflow_runs[0];

    if (!run) {
      return res.json({
        status: "waiting",
        message: "Waiting for GitHub Actions"
      });
    }

    if (run.status !== "completed") {
      return res.json({
        status: run.status,
        message: "APK is being built"
      });
    }

    if (run.conclusion !== "success") {
      return res.json({
        status: "failed",
        conclusion: run.conclusion,
        message: "APK build failed",
        actionsUrl: run.html_url
      });
    }

    const { data: artifacts } =
      await github.rest.actions.listWorkflowRunArtifacts({
        owner: OWNER,
        repo: REPO,
        run_id: run.id
      });

    const artifact = artifacts.artifacts.find(
      item => item.name === "GEDO-X-USER-APK" && !item.expired
    );

    if (!artifact) {
      return res.json({
        status: "completed",
        message: "Build succeeded, waiting for APK artifact"
      });
    }

    res.json({
      status: "success",
      message: "APK build completed successfully",
      artifact: artifact.name,
      downloadUrl: `/api/build/${branch}/apk`,
      actionsUrl: run.html_url
    });

  } catch (error) {
    console.error("STATUS ERROR:", error.message);
    res.status(500).json({ error: "Could not retrieve build status" });
  }
});

app.get("/api/build/:branch/apk", async (req, res) => {
  try {
    const { branch } = req.params;

    if (!/^build-[a-zA-Z0-9-]+$/.test(branch)) {
      return res.status(400).json({ error: "Invalid build ID" });
    }

    const { data } = await github.rest.actions.listWorkflowRunsForRepo({
      owner: OWNER,
      repo: REPO,
      branch,
      per_page: 10
    });

    const run = data.workflow_runs[0];

    if (!run || run.status !== "completed" ||
        run.conclusion !== "success") {
      return res.status(409).json({
        error: "APK is not ready"
      });
    }

    const { data: artifacts } =
      await github.rest.actions.listWorkflowRunArtifacts({
        owner: OWNER,
        repo: REPO,
        run_id: run.id
      });

    const artifact = artifacts.artifacts.find(
      item => item.name === "GEDO-X-USER-APK" && !item.expired
    );

    if (!artifact) {
      return res.status(404).json({ error: "APK artifact not found" });
    }

    const url =
      `https://api.github.com/repos/${OWNER}/${REPO}/actions/artifacts/${artifact.id}/zip`;

    const response = await fetch(url, {
      headers: {
        Authorization: `Bearer ${TOKEN}`,
        Accept: "application/vnd.github+json"
      }
    });

    if (!response.ok || !response.body) {
      return res.status(502).json({
        error: "Could not download APK artifact"
      });
    }

    res.setHeader("Content-Type", "application/zip");
    res.setHeader(
      "Content-Disposition",
      'attachment; filename="GEDO-X-USER-APK.zip"'
    );

    Readable.fromWeb(response.body).pipe(res);

  } catch (error) {
    console.error("DOWNLOAD ERROR:", error.message);

    if (!res.headersSent) {
      res.status(500).json({ error: "APK download failed" });
    }
  }
});

app.listen(PORT, "0.0.0.0", () => {
  console.log(`GEDO X server running on port ${PORT}`);
});
