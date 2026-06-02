# React JS Crash Course for TrustAuth Admin UI
### UI Series | DOC UI-1 of 3

> You don't need to learn *all* of React. You just need to learn the parts required to build a B2B Admin Dashboard. This document focuses exclusively on the 20% of React you will use 80% of the time.

---

## 1. Components — The Building Blocks
A React application is just a tree of functions that return HTML (JSX).

**How you'll use it in TrustAuth:**
Instead of writing a massive HTML file, you break the UI into reusable pieces: `<Sidebar />`, `<StatCard />`, `<TenantTable />`.

```jsx
// A simple React Component (always starts with a Capital letter)
export default function StatCard({ title, value }) {
  return (
    <div className="card">
      <h3>{title}</h3>
      <p className="big-number">{value}</p>
    </div>
  );
}

// How it's used in the Dashboard:
<StatCard title="Total Logins Today" value="12,450" />
<StatCard title="Active Tenants" value="5" />
```

## 2. State (`useState`) — Remembering Things
If a variable changes and you want the screen to update automatically, you must use `useState`. 

**How you'll use it in TrustAuth:**
Storing the list of tenants from the API, tracking if a modal is open, or keeping track of form inputs.

```jsx
import { useState } from 'react';

export default function TenantManager() {
  // syntax: const [currentValue, functionToUpdateValue] = useState(initialValue);
  const [isModalOpen, setIsModalOpen] = useState(false);

  return (
    <div>
      <button onClick={() => setIsModalOpen(true)}>Add Tenant</button>
      
      {/* If isModalOpen is true, render the modal */}
      {isModalOpen && (
        <div className="modal">
           <h2>Create New Tenant</h2>
           <button onClick={() => setIsModalOpen(false)}>Close</button>
        </div>
      )}
    </div>
  );
}
```

## 3. Side Effects (`useEffect`) — Talking to the Outside World
When your component loads, you often need to fetch data from your Spring Boot API. `useEffect` runs code *after* the component renders.

**How you'll use it in TrustAuth:**
Fetching the `/api/v1/admin/audit/stats` data when the Dashboard page loads.

```jsx
import { useState, useEffect } from 'react';
import axios from 'axios';

export default function AuditDashboard() {
  const [stats, setStats] = useState(null);
  const [isLoading, setIsLoading] = useState(true);

  // The empty array [] means "only run this ONCE when the page loads"
  useEffect(() => {
    // 1. Fetch data from Spring Boot
    axios.get('http://localhost:8080/api/v1/admin/audit/stats')
      .then(response => {
        // 2. Save it to state
        setStats(response.data);
        setIsLoading(false);
      })
      .catch(error => console.error("Failed to fetch", error));
  }, []); // <--- Dependency array

  if (isLoading) return <div>Loading dashboard...</div>;

  return <div>Total Logins: {stats.totalEvents}</div>;
}
```

## 4. Props vs State — The Golden Rule
- **State** is internal memory. (e.g., "Is this specific dropdown open?")
- **Props** are arguments passed down from a parent. (e.g., The `Dashboard` fetches data, and passes `data` as a prop to the `StatCard`).

## 5. JSX — HTML mixed with JavaScript
In React, you write HTML directly in JavaScript. To use a JS variable inside HTML, wrap it in `{curly braces}`.

```jsx
const userRole = "SUPER_ADMIN";
const tenants = ["Acme Corp", "Globex", "Initech"];

return (
  <div>
    <h1>Welcome, {userRole}</h1>
    
    {/* Loop through an array and render HTML for each item */}
    <ul>
      {tenants.map(tenant => (
        <li key={tenant}>{tenant}</li>
      ))}
    </ul>
  </div>
);
```

---

## 💡 Quick Interview Cheat Sheet for React

**Q: What is the Virtual DOM?**
> "React keeps a lightweight copy of the real DOM in memory. When state changes, it updates the Virtual DOM, compares it to the previous version (Diffing), and then only updates the exact HTML elements that changed in the real browser. This makes it very fast."

**Q: Why use Hooks instead of Classes?**
> "Hooks like `useState` and `useEffect` allow us to write functional components. They are easier to read, less prone to `this` keyword bugs, and allow us to share logic across components much easier."

**Q: What happens if you forget the dependency array `[]` in `useEffect`?**
> "It will run on every single render. If that `useEffect` fetches data and updates state, updating state causes a re-render, which runs `useEffect` again... creating an infinite loop that crashes the browser."
