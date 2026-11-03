import { describe, expect, it } from "vitest";
import { safeDestination, validateAuthForm, validateEmail, validateNewPassword } from "./validation";

describe("auth validation", () => {
  it("requires a dotted email domain like the backend", () => {
    expect(validateEmail("dev@example.com")).toBeUndefined();
    expect(validateEmail("dev@localhost")).toBeDefined();
    expect(validateEmail("  ")).toBe("Email is required");
  });

  it("enforces password length in bytes and rejects the email as password", () => {
    expect(validateNewPassword("short", "a@b.co")).toMatch(/at least 8/);
    expect(validateNewPassword("x".repeat(73), "a@b.co")).toMatch(/too long/);
    expect(validateNewPassword("é".repeat(37), "a@b.co")).toMatch(/too long/); // 74 bytes
    expect(validateNewPassword("A@B.CO-ok", "a@b.co")).toBeUndefined();
    expect(validateNewPassword("dev@example.com", "dev@example.com")).toMatch(/same as your email/);
  });

  it("does not apply registration password rules on sign-in", () => {
    expect(validateAuthForm("login", { email: "dev@example.com", password: "old", fullName: "" })).toEqual({});
    expect(validateAuthForm("login", { email: "dev@example.com", password: "", fullName: "" }).password).toBeDefined();
  });

  it("validates every registration field", () => {
    const errors = validateAuthForm("register", { email: "nope", password: "123", fullName: "<b>" });
    expect(Object.keys(errors).sort()).toEqual(["email", "fullName", "password"]);
  });

  it("only allows same-app post-login destinations", () => {
    expect(safeDestination("/github?x=1")).toBe("/github?x=1");
    expect(safeDestination("//evil.example")).toBe("/");
    expect(safeDestination("https://evil.example")).toBe("/");
    expect(safeDestination("/login")).toBe("/");
    expect(safeDestination(undefined)).toBe("/");
  });
});
