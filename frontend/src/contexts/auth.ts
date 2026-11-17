import { createContext, useContext } from 'react';

export interface User {
  username: string;
  email: string;
  roles: string[];
}

export interface AuthContextType {
  user: User | null;
  token: string | null;
  login: (username: string, password: string) => Promise<void>;
  logout: () => void;
  isLoading: boolean;
}

/**
 * Контекст аутентификации и хук доступа к нему вынесены в отдельный модуль
 * (без JSX), чтобы файл `AuthContext.tsx` экспортировал только компонент —
 * это требование react-refresh (`only-export-components`).
 */
export const AuthContext = createContext<AuthContextType | undefined>(undefined);

export const useAuth = () => {
  const context = useContext(AuthContext);
  if (!context) {
    throw new Error('useAuth must be used within an AuthProvider');
  }
  return context;
};
