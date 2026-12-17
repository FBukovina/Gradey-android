import { strict as assert } from "node:assert";
import { secretsMatch } from "../functions/_shared/http.ts";

Deno.test("secretsMatch accepts only the exact configured secret", () => {
  assert.equal(secretsMatch("fixture-cron", "fixture-cron"), true);
  assert.equal(secretsMatch("Bearer key", "Bearer key"), true);
  for (const provided of ["", "fixture-cro", "fixture-cronx", "Fixture-cron", "x", null, undefined]) {
    assert.equal(secretsMatch(provided, "fixture-cron"), false, String(provided));
  }
  for (const expected of ["", null, undefined]) {
    assert.equal(secretsMatch("", expected), false);
    assert.equal(secretsMatch("anything", expected), false);
  }
});
