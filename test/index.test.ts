import { describe, expect, it } from "vitest";
import worker from "../src/index";

const env = {
  API_VERSION: "v1",
  DB: {} as D1Database
};

describe("MTZ-KRDRX catalog API", () => {
  it("returns service health", async () => {
    const response = await worker.fetch(
      new Request("https://catalog.example/v1/health"),
      env
    );
    const body = await response.json() as { status: string; service: string; version: string };

    expect(response.status).toBe(200);
    expect(body.status).toBe("ok");
    expect(body.service).toBe("mtz-krdrx-catalog-api");
    expect(body.version).toBe("v1");
  });

  it("rejects unsupported methods", async () => {
    const response = await worker.fetch(
      new Request("https://catalog.example/v1/health", { method: "POST" }),
      env
    );

    expect(response.status).toBe(405);
  });

  it("rejects an unsupported platform filter", async () => {
    const response = await worker.fetch(
      new Request("https://catalog.example/v1/themes?platform=android"),
      env
    );

    expect(response.status).toBe(400);
  });

  it("returns 404 for unknown routes", async () => {
    const response = await worker.fetch(
      new Request("https://catalog.example/not-found"),
      env
    );

    expect(response.status).toBe(404);
  });
});
