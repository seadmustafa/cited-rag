import '@fontsource-variable/schibsted-grotesk/wght.css';
import '@fontsource-variable/literata/wght.css';
import '@fontsource-variable/archivo/wght.css';
import '@fontsource/courier-prime/latin-400.css';
import './styles/base.css';
import './styles/pages.css';
import './styles/table.css';
import './styles/reading.css';
import './styles/quality.css';
import './styles/manage.css';
import { createRoot } from 'react-dom/client';
import { App } from './App';

createRoot(document.getElementById('root')!).render(<App />);
