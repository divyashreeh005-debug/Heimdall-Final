import { beforeEach, describe, expect, it, vi } from "vitest";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { AuthPage } from "./AuthPage";

const authMocks = vi.hoisted(() => ({
  signIn: vi.fn(),
  signUp: vi.fn(),
}));

vi.mock("../auth/AuthContext", () => ({
  useAuth: () => ({ user: null, signIn: authMocks.signIn, signUp: authMocks.signUp }),
}));

describe("AuthPage", () => {
  beforeEach(() => {
    authMocks.signIn.mockReset();
    authMocks.signUp.mockReset();
    authMocks.signIn.mockResolvedValue(undefined);
    authMocks.signUp.mockResolvedValue(undefined);
  });

  it("submits login credentials through the authentication context", async () => {
    render(<MemoryRouter><AuthPage mode="login" /></MemoryRouter>);
    fireEvent.change(screen.getByLabelText("Email"), { target: { value: "dev@example.com" } });
    fireEvent.change(screen.getByLabelText("Password"), { target: { value: "correct-horse-battery" } });
    fireEvent.click(screen.getByRole("button", { name: "Sign in" }));

    await waitFor(() => expect(authMocks.signIn).toHaveBeenCalledWith("dev@example.com", "correct-horse-battery"));
  });

  it("submits registration details through the authentication context", async () => {
    render(<MemoryRouter><AuthPage mode="register" /></MemoryRouter>);
    fireEvent.change(screen.getByLabelText("Full name"), { target: { value: "Dev User" } });
    fireEvent.change(screen.getByLabelText("Email"), { target: { value: "dev@example.com" } });
    fireEvent.change(screen.getByLabelText("Password"), { target: { value: "correct-horse-battery" } });
    fireEvent.click(screen.getByRole("button", { name: "Create account" }));

    await waitFor(() => expect(authMocks.signUp).toHaveBeenCalledWith("dev@example.com", "correct-horse-battery", "Dev User"));
  });

  it("shows a safe error when authentication fails", async () => {
    authMocks.signIn.mockRejectedValueOnce(new Error("Invalid email or password"));
    render(<MemoryRouter><AuthPage mode="login" /></MemoryRouter>);
    fireEvent.change(screen.getByLabelText("Email"), { target: { value: "dev@example.com" } });
    fireEvent.change(screen.getByLabelText("Password"), { target: { value: "incorrect-password" } });
    fireEvent.click(screen.getByRole("button", { name: "Sign in" }));

    expect(await screen.findByRole("alert")).toHaveTextContent("Invalid email or password");
  });

  it("blocks submission and shows field errors for invalid registration input", async () => {
    render(<MemoryRouter><AuthPage mode="register" /></MemoryRouter>);
    fireEvent.change(screen.getByLabelText("Full name"), { target: { value: "Dev User" } });
    fireEvent.change(screen.getByLabelText("Email"), { target: { value: "not-an-email" } });
    fireEvent.change(screen.getByLabelText("Password"), { target: { value: "short" } });
    fireEvent.click(screen.getByRole("button", { name: "Create account" }));

    expect(await screen.findByText("Enter a valid email address")).toBeInTheDocument();
    expect(screen.getByText(/at least 8 characters/i, { selector: "p#password-error" })).toBeInTheDocument();
    expect(authMocks.signUp).not.toHaveBeenCalled();
  });

  it("shows server-side field errors next to the field", async () => {
    const { ApiClientError } = await import("../api/types");
    authMocks.signUp.mockRejectedValueOnce(new ApiClientError("Please correct the highlighted fields", 400, { code: "VALIDATION_FAILED", fieldErrors: { email: "Must be a valid email address" } }));
    render(<MemoryRouter><AuthPage mode="register" /></MemoryRouter>);
    fireEvent.change(screen.getByLabelText("Full name"), { target: { value: "Dev User" } });
    fireEvent.change(screen.getByLabelText("Email"), { target: { value: "dev@example.com" } });
    fireEvent.change(screen.getByLabelText("Password"), { target: { value: "correct-horse-battery" } });
    fireEvent.click(screen.getByRole("button", { name: "Create account" }));

    expect(await screen.findByText("Must be a valid email address")).toBeInTheDocument();
  });
});
