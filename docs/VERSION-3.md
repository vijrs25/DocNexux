# Version 3
Angular -> Spring Boot -> local Python worker -> YuNet / aligned SFace embeddings -> quality-first constrained clustering -> SQLite cached observations.
Spring Boot persists manually confirmed assignments in local JSON. The worker receives these assignments with the inventory manifest on each run. Group covers use aligned face-only JPEGs, never uploaded. Java controls file operations and safe copying.

Research-only InsightFace model weights are not bundled; common model zoo licensing:
https://github.com/deepinsight/insightface/blob/master/model_zoo/README.md
The included OpenCV model licenses are in ai/models.
