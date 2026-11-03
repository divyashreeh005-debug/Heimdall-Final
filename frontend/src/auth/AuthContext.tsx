import { createContext, useCallback, useContext, useEffect, useMemo, useRef, useState } from "react";
import type { ReactNode } from "react";
import { fetchCurrentUser, loginUser, logoutUser, registerUser, setUnauthorizedHandler, type SessionUser } from "../api/client";

type AuthContextValue = {
  user: SessionUser | null;
  loading: boolean;
  /** True when a signed-in session was rejected by the backend (expired or revoked). */
  sessionExpired: boolean;
  signIn: (email: string, password: string) => Promise<void>;
  signUp: (email: string, password: string, fullName: string) => Promise<void>;
  signOut: () => Promise<void>;
  refresh: () => Promise<void>;
};
const AuthContext = createContext<AuthContextValue | null>(null);

export function AuthProvider({ children }: { children: ReactNode }) {
  const [user, setUser] = useState<SessionUser | null>(null);
  const [loading, setLoading] = useState(true);
  const [sessionExpired, setSessionExpired] = useState(false);
  // While a deliberate sign-out is in flight, late 401s from in-flight requests are expected, not "expiry".
  const signingOut = useRef(false);

  const refresh = useCallback(async () => {
    try { setUser(await fetchCurrentUser()); }
    catch { setUser(null); }
    finally { setLoading(false); }
  }, []);

  useEffect(() => { void refresh(); }, [refresh]);

  // Any authenticated API call that comes back 401 means the session is gone: drop local state so
  // <RequireAuth> sends the person to the sign-in page instead of leaving a half-working screen.
  useEffect(() => {
    setUnauthorizedHandler(() => {
      if (signingOut.current) return;
      setSessionExpired(true);
      setUser(null);
    });
    return () => setUnauthorizedHandler(null);
  }, []);

  const signIn = useCallback(async (email: string, password: string) => {
    const next = await loginUser({ email, password });
    signingOut.current = false;
    setSessionExpired(false);
    setUser(next);
  }, []);

  const signUp = useCallback(async (email: string, password: string, fullName: string) => {
    const next = await registerUser({ email, password, fullName });
    signingOut.current = false;
    setSessionExpired(false);
    setUser(next);
  }, []);

  const signOut = useCallback(async () => {
    signingOut.current = true;
    try { await logoutUser(); }
    finally { setSessionExpired(false); setUser(null); }
  }, []);

  const value = useMemo(
    () => ({ user, loading, sessionExpired, signIn, signUp, signOut, refresh }),
    [user, loading, sessionExpired, signIn, signUp, signOut, refresh],
  );
  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

export function useAuth() {
  const value = useContext(AuthContext);
  if (!value) throw new Error("useAuth must be used inside AuthProvider");
  return value;
}
