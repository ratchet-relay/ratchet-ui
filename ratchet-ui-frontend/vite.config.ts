import { defineConfig } from "vite";

// Development: `npm run dev` serves the app and forwards /api to the Spring Boot backend.
// Build: the files go to target/dist; Maven packs them under META-INF/resources, where Spring Boot serves them.
export default defineConfig({
  build: {
    outDir: "target/dist",
    emptyOutDir: true,
  },
  server: {
    proxy: {
      "/api": "http://localhost:8080",
    },
  },
});
