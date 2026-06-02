# Step-by-Step Implementation Guide
### UI Series | DOC UI-3 of 3

> How to actually start coding the UI today. Follow these exact terminal commands and code snippets.

---

## Step 1: Initialize the Project

We use **Vite** because it is 100x faster than traditional Create-React-App.

Open your terminal in the `scratch` folder (outside the spring boot folder):
```bash
# 1. Create the React app
npm create vite@latest trustauth-admin-ui -- --template react

# 2. Go into the folder and install dependencies
cd trustauth-admin-ui
npm install

# 3. Install our routing and API tools
npm install react-router-dom axios

# 4. Install Tailwind CSS for styling
npm install -D tailwindcss postcss autoprefixer
npx tailwindcss init -p
```

Configure `tailwind.config.js` so it knows where your files are:
```javascript
export default {
  content: [
    "./index.html",
    "./src/**/*.{js,ts,jsx,tsx}",
  ],
  theme: {
    extend: {},
  },
  plugins: [],
}
```
Add these 3 lines to `src/index.css`:
```css
@tailwind base;
@tailwind components;
@tailwind utilities;
```

## Step 2: Build the Login Page (`src/pages/Login.jsx`)

```jsx
import { useState, useContext } from 'react';
import { useNavigate } from 'react-router-dom';
import axios from 'axios';
import { AuthContext } from '../context/AuthContext';

export default function Login() {
  const [username, setUsername] = useState('');
  const [password, setPassword] = useState('');
  const [error, setError] = useState('');
  
  const { login } = useContext(AuthContext);
  const navigate = useNavigate();

  const handleLogin = async (e) => {
    e.preventDefault();
    try {
      // Call Spring Boot API
      const response = await axios.post('http://localhost:8080/api/v1/auth/login', {
        username,
        password
      });
      
      // Save token to context
      login(response.data.accessToken);
      
      // Redirect to dashboard
      navigate('/dashboard');
    } catch (err) {
      setError('Invalid credentials or account locked.');
    }
  };

  return (
    <div className="flex h-screen items-center justify-center bg-slate-900">
      <form onSubmit={handleLogin} className="bg-white p-8 rounded-xl shadow-2xl w-96">
        <h2 className="text-2xl font-bold mb-6 text-center text-slate-800">
          TrustAuth Admin
        </h2>
        
        {error && <div className="bg-red-100 text-red-600 p-3 rounded mb-4">{error}</div>}

        <input
          type="text"
          placeholder="Admin Username"
          className="w-full border p-3 rounded mb-4 focus:outline-blue-500"
          value={username}
          onChange={(e) => setUsername(e.target.value)}
        />
        
        <input
          type="password"
          placeholder="Password"
          className="w-full border p-3 rounded mb-6 focus:outline-blue-500"
          value={password}
          onChange={(e) => setPassword(e.target.value)}
        />

        <button type="submit" className="w-full bg-blue-600 text-white p-3 rounded hover:bg-blue-700">
          Sign In
        </button>
      </form>
    </div>
  );
}
```

## Step 3: Build the Dashboard Data Fetcher (`src/pages/Dashboard.jsx`)

This component fetches data from your Audit stats endpoint using the Axios interceptor we created in DOC UI-2.

```jsx
import { useState, useEffect } from 'react';
import api from '../services/api'; // The interceptor we built

export default function Dashboard() {
  const [stats, setStats] = useState(null);
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    // Because we use the 'api' interceptor, the JWT is automatically attached!
    api.get('/admin/audit/stats')
      .then(response => {
        setStats(response.data);
        setLoading(false);
      })
      .catch(err => {
        console.error("Failed to load stats", err);
      });
  }, []);

  if (loading) return <div className="p-10 text-xl font-semibold">Loading stats...</div>;

  return (
    <div>
      <h1 className="text-3xl font-bold mb-8 text-slate-800">Platform Overview</h1>
      
      {/* Grid of Stat Cards */}
      <div className="grid grid-cols-1 md:grid-cols-3 gap-6">
        <div className="bg-white p-6 rounded-xl shadow border border-slate-100">
          <p className="text-sm text-slate-500 font-medium uppercase">Total Events</p>
          <p className="text-4xl font-bold text-slate-800 mt-2">{stats.totalEvents}</p>
        </div>

        <div className="bg-white p-6 rounded-xl shadow border border-slate-100">
          <p className="text-sm text-slate-500 font-medium uppercase">Unique Users</p>
          <p className="text-4xl font-bold text-blue-600 mt-2">{stats.uniqueUsers}</p>
        </div>

        <div className="bg-white p-6 rounded-xl shadow border border-slate-100">
          <p className="text-sm text-slate-500 font-medium uppercase">Policy Block Rate</p>
          <p className="text-4xl font-bold text-red-500 mt-2">
            {stats.blockRatePercentage.toFixed(2)}%
          </p>
        </div>
      </div>
    </div>
  );
}
```

## Summary for Interviews
If an interviewer asks how you built the frontend:
1. "I used **React with Vite** for fast builds."
2. "I used **Tailwind CSS** for rapid UI styling."
3. "State management is handled via **React Context API** for global auth state, and `useState` for local component state."
4. "I used **Axios Interceptors** to automatically attach the JWT Bearer token to every request and automatically log the user out if the API returns a 401."
