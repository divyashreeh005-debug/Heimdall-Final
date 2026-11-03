/**
 * Client-side mirror of the backend rules in AuthDtos. The backend remains the authority; these
 * checks exist so people get immediate, field-level feedback instead of a round trip.
 */
export const EMAIL_MAX = 254;
export const PASSWORD_MIN = 8;
/** bcrypt only uses the first 72 bytes, so the backend rejects anything longer. */
export const PASSWORD_MAX_BYTES = 72;
export const FULL_NAME_MAX = 100;

const EMAIL_PATTERN = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;
// eslint-disable-next-line no-control-regex
const FULL_NAME_FORBIDDEN = /[\u0000-\u001f\u007f<>]/;

export type AuthFieldErrors = Partial<Record<"email" | "password" | "fullName", string>>;

const utf8Length = (value: string) => new TextEncoder().encode(value).length;

export function validateEmail(value: string): string | undefined {
  const email = value.trim();
  if (!email) return "Email is required";
  if (email.length > EMAIL_MAX) return `Email must be at most ${EMAIL_MAX} characters`;
  if (!EMAIL_PATTERN.test(email)) return "Enter a valid email address";
  return undefined;
}

export function validateNewPassword(value: string, email: string): string | undefined {
  if (!value) return "Password is required";
  if (!value.trim()) return "Password must not be blank";
  if (value.length < PASSWORD_MIN) return `Password must be at least ${PASSWORD_MIN} characters`;
  if (utf8Length(value) > PASSWORD_MAX_BYTES) return "Password is too long (maximum 72 bytes)";
  if (value.toLowerCase() === email.trim().toLowerCase()) return "Password must not be the same as your email address";
  return undefined;
}

export function validateFullName(value: string): string | undefined {
  const name = value.trim();
  if (!name) return "Full name is required";
  if (name.length > FULL_NAME_MAX) return `Full name must be at most ${FULL_NAME_MAX} characters`;
  if (FULL_NAME_FORBIDDEN.test(name)) return "Full name contains invalid characters";
  return undefined;
}

export function validateAuthForm(
  mode: "login" | "register",
  input: { email: string; password: string; fullName: string },
): AuthFieldErrors {
  const errors: AuthFieldErrors = {};
  const email = validateEmail(input.email);
  if (email) errors.email = email;
  if (mode === "register") {
    const name = validateFullName(input.fullName);
    if (name) errors.fullName = name;
    const password = validateNewPassword(input.password, input.email);
    if (password) errors.password = password;
  } else if (!input.password) {
    // Sign-in must not enforce the registration rules: older accounts may predate them.
    errors.password = "Password is required";
  }
  return errors;
}

/** Only same-app absolute paths are accepted as post-login destinations (no open redirects). */
export function safeDestination(candidate: unknown): string {
  if (
    typeof candidate === "string" &&
    candidate.startsWith("/") &&
    !candidate.startsWith("//") &&
    !candidate.startsWith("/\\") &&
    !/^\/(login|register)(\/|\?|$)/.test(candidate)
  ) {
    return candidate;
  }
  return "/";
}
