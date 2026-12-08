import react from "@vitejs/plugin-react";
import { defineConfig } from "vitest/config";

/** The backend `npm run dev` forwards to (`./mvnw -pl ratchet-ui-backend -am spring-boot:run`). */
const BACKEND = "http://localhost:8080";

// Build: straight into target/classes/META-INF/resources, where the jar takes the app from and
// Spring Boot serves it. Development: the app on 5173, the API and the OAuth paths forwarded to the
// backend with the browser's Host kept, so a dev install's public URL is http://localhost:5173.
export default defineConfig({
    plugins: [react()],
    build: {
        outDir: "target/classes/META-INF/resources",
        emptyOutDir: true,
        // Every bundled package's license, in the jar beside the app (their notices must ship).
        license: { fileName: "licenses.md" },
    },
    server: {
        port: 5173,
        strictPort: true,
        proxy: {
            "/api": BACKEND,
            "/oauth2": BACKEND,
            "/login/oauth2": BACKEND,
        },
    },
    test: {
        environment: "jsdom",
        include: ["src/**/*.test.{ts,tsx}", "eslint-rules/**/*.test.js"],
        setupFiles: ["src/test/setup.ts"],
        restoreMocks: true,
    },
});
