# TrustAuth Admin UI Architecture
### UI Series | DOC UI-2 of 3

> How to structure a modern React application for a B2B Admin Dashboard.
> We will use Vite (bundler), React Router (navigation), and Tailwind CSS (styling).

---

## 1. Project Folder Structure

A clean architecture prevents spaghetti code. Here is how you should structure the TrustAuth admin UI:

```text
src/
 ├── assets/          # Images, logos
 ├── components/      # Reusable UI pieces (Buttons, Inputs, Cards)
 │    ├── common/     # Generic (Button.jsx, Modal.jsx)
 │    └── layout/     # Structural (Sidebar.jsx, Topbar.jsx)
 ├── pages/           # Full screen views (Dashboard.jsx, Login.jsx)
 ├── services/        # API calls to Spring Boot (api.js, authService.js)
 ├── context/         # Global state (AuthContext.jsx)
 ├── utils/           # Helper functions (formatDate.js)
 ├── App.jsx          # Main entry point (Routes defined here)
 └── main.jsx         # Mounts React to the DOM
```

## 2. Handling JWT Authentication (The Right Way)

Since TrustAuth uses JWTs, your React app needs to attach the JWT to every API request. We do this using **Axios Interceptors**.

**File: `src/services/api.js`**
```javascript
import axios from 'axios';

const api = axios.create({
  baseURL: 'http://localhost:8080/api/v1',
});

// Intercept EVERY outgoing request and attach the JWT token
api.interceptors.request.use((config) => {
  const token = localStorage.getItem('jwt_token');
  if (token) {
    config.headers.Authorization = `Bearer ${token}`;
  }
  return config;
});

// Intercept EVERY incoming response to catch 401 Unauthorized
api.interceptors.response.use(
  (response) => response,
  (error) => {
    if (error.response && error.response.status === 401) {
      // Token expired! Clear storage and redirect to login
      localStorage.removeItem('jwt_token');
      window.location.href = '/login';
    }
    return Promise.reject(error);
  }
);

export default api;
```

## 3. Global Auth State (Context API)

You need to know if the user is logged in *everywhere* in the app (to show/hide the Sidebar, to protect routes).

**File: `src/context/AuthContext.jsx`**
```jsx
import { createContext, useState, useEffect } from 'react';

// 1. Create the Context
export const AuthContext = createContext();

// 2. Create the Provider (wraps the whole app)
export function AuthProvider({ children }) {
  const [isAuthenticated, setIsAuthenticated] = useState(false);

  useEffect(() => {
    // Check if token exists on page load
    const token = localStorage.getItem('jwt_token');
    if (token) setIsAuthenticated(true);
  }, []);

  const login = (token) => {
    localStorage.setItem('jwt_token', token);
    setIsAuthenticated(true);
  };

  const logout = () => {
    localStorage.removeItem('jwt_token');
    setIsAuthenticated(false);
  };

  return (
    <AuthContext.Provider value={{ isAuthenticated, login, logout }}>
      {children}
    </AuthContext.Provider>
  );
}
```

## 4. Protected Routes (React Router)

We don't want unauthenticated users accessing `/dashboard`.

**File: `src/App.jsx`**
```jsx
import { BrowserRouter, Routes, Route, Navigate } from 'react-router-dom';
import { useContext } from 'react';
import { AuthContext } from './context/AuthContext';
import Login from './pages/Login';
import Dashboard from './pages/Dashboard';
import Sidebar from './components/layout/Sidebar';

// A wrapper component that blocks access if not logged in
function ProtectedRoute({ children }) {
  const { isAuthenticated } = useContext(AuthContext);
  if (!isAuthenticated) return <Navigate to="/login" />;
  
  return (
    <div className="flex">
      <Sidebar />
      <main className="flex-1 p-8 bg-gray-50 min-h-screen">
        {children}
      </main>
    </div>
  );
}

export default function App() {
  return (
    <BrowserRouter>
      <Routes>
        <Route path="/login" element={<Login />} />
        
        {/* Protected Routes */}
        <Route path="/dashboard" element={
          <ProtectedRoute>
            <Dashboard />
          </ProtectedRoute>
        } />
      </Routes>
    </BrowserRouter>
  );
}
```

## 5. UI Libraries (Don't build from scratch)

To make TrustAuth look like a FAANG-level product without spending months writing CSS:
1. **Tailwind CSS:** Utility classes for layout (e.g., `flex p-4 bg-blue-500 rounded-lg`).
2. **Shadcn UI** or **MUI (Material UI):** Pre-built accessible components (Tables, Modals, Dropdowns).
3. **Recharts:** For drawing the risk score and login volume graphs.
4. **React Hot Toast:** For beautiful success/error popups.
