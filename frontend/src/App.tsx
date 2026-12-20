import { BrowserRouter, Route, Routes } from 'react-router-dom';
import { FoundationStatusPage } from './pages/FoundationStatusPage';
import { NotFoundPage } from './pages/NotFoundPage';

export function App() {
  return (
    <BrowserRouter>
      <Routes>
        <Route path="/" element={<FoundationStatusPage />} />
        <Route path="*" element={<NotFoundPage />} />
      </Routes>
    </BrowserRouter>
  );
}

export default App;
