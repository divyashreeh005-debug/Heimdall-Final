import { createContext, useContext, useEffect, useState, ReactNode } from 'react';
import { apiRequest, fetchCsrfToken } from '../api/client';

interface User {
  userId: string;
  email: string;
  fullName: string;
  role: string;
  connectedInstallationsCount: number;
}

interface AuthContextType {
  user: User | null;
  loading: boolean;
  sessionExpired: boolean;
  signIn: (email: string, password: string) => Promise<void>;
  signUp: (email: string, password: string, fullName: string) => Promise<void>;
  signOut: () => Promise<void>;
}

const AuthContext = createContext<AuthContextType | undefined>(undefined);

export function AuthProvider({ children }: { children: ReactNode }) {
  const [user, setUser] = useState<User | null>(null);
  const [loading, setLoading] = useState(true);
  const [sessionExpired, setSessionExpired] = useState(false);

  async function loadUser() {
    try {
      await fetchCsrfToken(); // Ensure CSRF token is ready
      const data = await apiRequest<User>('/auth/me');
      setUser(data);
      setSessionExpired(false);
    } catch (err: any) {
      if (err.status === 401) {
        setUser(null);
      } else {
        console.error('Failed to load user session', err);
      }
    } finally {
      setLoading(false);
    }
  }

  useEffect(() => {
    void loadUser();
  }, []);

  async function signIn(email: string, password: string) {
    const data = await apiRequest<User>('/auth/login', {
      method: 'POST',
      body: JSON.stringify({ email, password }),
    });
    setUser(data);
    setSessionExpired(false);
  }

  async function signUp(email: string, password: string, fullName: string) {
    const data = await apiRequest<User>('/auth/register', {
      method: 'POST',
      body: JSON.stringify({ email, password, fullName }),
    });
    setUser(data);
    setSessionExpired(false);
  }

  async function signOut() {
    try {
      await apiRequest('/auth/logout', { method: 'POST' });
    } catch (err) {
      // Ignore errors on logout
    } finally {
      setUser(null);
    }
  }

  return (
    <AuthContext.Provider value={{ user, loading, sessionExpired, signIn, signUp, signOut }}>
      {children}
    </AuthContext.Provider>
  );
}

export function useAuth() {
  const context = useContext(AuthContext);
  if (context === undefined) {
    throw new Error('useAuth must be used within an AuthProvider');
  }
  return context;
}