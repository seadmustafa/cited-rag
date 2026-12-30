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
import './styles/account.css';
import { createRoot } from 'react-dom/client';
import { App } from './App';
import { keycloakUrl, signInWithKeycloak } from './auth';
import { Stopped } from './components/Enter';

const root = createRoot(document.getElementById('root')!);

if (import.meta.env.VITE_KEYCLOAK_URL)
  signInWithKeycloak(() => location.reload()).then(
    (session) => root.render(<App session={session} />),
    () => root.render(
      <Stopped title="Keycloak does not answer">
        <p className="enter-lead">Nothing useful came back from {keycloakUrl}. Start it with <code>docker compose up</code>, then try again.</p>
        <p><button className="is-primary" onClick={() => location.assign('/')}>Try again</button></p>
      </Stopped>,
    ),
  );
else root.render(<App />);
