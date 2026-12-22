import { lazy, Suspense } from "react";
import { Routes, Route, Navigate, Outlet, useParams } from "react-router";
import HealthPage from "./pages/HealthPage";
import SoknaderPage from "./pages/SoknaderPage.tsx";
import LandingPage from "./pages/LandingPage";
import SoknadPage from "./pages/SoknadPage";
import SkjemaSteg1Page from "./pages/SkjemaSteg1Page";
import SkjemaSteg2Page from "./pages/SkjemaSteg2Page";
import SkjemaSteg3Page from "./pages/SkjemaSteg3Page";
import OppsummeringPage from "./pages/OppsummeringPage";
import KvitteringPage from "./pages/KvitteringPage";
import TilskuddsbrevPage from "./pages/TilskuddsbrevPage";
import SluttrapportPage from "./pages/SluttrapportPage";
import SokRefusjonPage from "./pages/SokRefusjonPage";
import { useSoknadDraft } from "./context/SoknadDraftContext";
import { SoknadDraftProvider } from "./providers/SoknadDraftProvider";
import { SkjemaFormProvider } from "./providers/SkjemaFormProvider.tsx";
import { ScrollToTop } from "./components/ScrollToTop";
import { SOKNADER_PATH } from "./utils/constants";
import { useOrganisasjoner } from "./hooks/useOrganisasjoner";
import ManglerTilgangPage from "./pages/ManglerTilgangPage";
import TilgangFeilPage from "./pages/TilgangFeilPage";
import { useSession } from "./hooks/useSession";
import { BodyShort, Loader, VStack } from "@navikt/ds-react";
import LoginRequiredPage from "./pages/LoginRequiredPage";
import TilgangKunKOMMPage from "./pages/TilgangKunKOMMPage.tsx";
import { isFeatureEnabled } from "./utils/featureFlags";
const SkjemaV2Layout = lazy(() => import("./v2/SkjemaLayout"));
const SoknadV2Page = lazy(() => import("./v2/pages/SoknadPage"));
const SkjemaV2Steg1Page = lazy(() => import("./v2/pages/SkjemaSteg1Page"));
const SkjemaV2Steg2Page = lazy(() => import("./v2/pages/SkjemaSteg2Page"));
const SkjemaV2Steg3Page = lazy(() => import("./v2/pages/SkjemaSteg3Page"));
const UtkastV2StartSteg = lazy(() => import("./v2/UtkastStartSteg"));
const OppsummeringV2Page = lazy(() => import("./v2/pages/OppsummeringPage"));
const KvitteringV2Page = lazy(() => import("./v2/pages/KvitteringPage"));
const VedtakV2Page = lazy(() => import("./v2/pages/VedtakPage"));
const AvsluttetSoknadV2Page = lazy(() => import("./v2/pages/AvsluttetSoknadPage"));
const SoknaderV2Page = lazy(() => import("./v2/pages/SoknaderPage"));
const TilskuddsbrevV2Page = lazy(() => import("./v2/pages/TilskuddsbrevPage"));
const SluttrapportV2Page = lazy(() => import("./v2/pages/SluttrapportPage"));
const SokRefusjonV2Page = lazy(() => import("./v2/pages/SokRefusjonPage"));
const ForhandsvarselSvarV2Page = lazy(() => import("./v2/pages/ForhandsvarselSvarPage"));

/** Med [nyttUtkast] finnes det ikke noe utkast ennå. Steg 1 oppretter det når deltakeren er bekreftet. */
function SkjemaDraftRoute({ nyttUtkast = false }: { nyttUtkast?: boolean }) {
  const { id } = useParams<{ id: string }>();
  if (nyttUtkast) {
    return (
      <SoknadDraftProvider draftId={null}>
        <SkjemaDraftOutlet />
      </SoknadDraftProvider>
    );
  }
  if (!id) {
    return <Navigate to={SOKNADER_PATH} replace />;
  }
  return (
    <SoknadDraftProvider draftId={id}>
      <SkjemaDraftOutlet />
    </SoknadDraftProvider>
  );
}

function SkjemaDraftOutlet() {
  const { draftId, status, hydrated } = useSoknadDraft();

  if (hydrated && status === "innsendt") {
    return <Navigate to={`/skjema/${draftId}/kvittering`} replace />;
  }

  return (
    <SkjemaFormProvider>
      <Outlet />
    </SkjemaFormProvider>
  );
}

/** Åpner utkastet på steg 2 når steg 1 er fylt ut, ellers på steg 1. */
function UtkastStartSteg() {
  const { hydrated, bekreftetDeltaker } = useSoknadDraft();
  if (!hydrated) {
    return (
      <VStack align="center" padding="space-32">
        <Loader size="large" title="Henter utkastet" />
      </VStack>
    );
  }
  return <Navigate to={bekreftetDeltaker ? "steg-2" : "steg-1"} replace />;
}

function OrganisasjonerGate() {
  const { authenticated, error: sessionError, isLoading: isSessionLoading } = useSession();
  const { organisasjoner, error, isLoading } = useOrganisasjoner();
  if (isSessionLoading) {
    return (
      <VStack align="center" gap="space-4" padding="space-32">
        <Loader size="large" title="Sjekker innlogging" />
        <BodyShort>Sjekker innlogging …</BodyShort>
      </VStack>
    );
  }
  if (sessionError || !authenticated) {
    return <LoginRequiredPage />;
  }
  if (error) {
    return <TilgangFeilPage />;
  }
  if (!isLoading && organisasjoner.length === 0) {
    return <ManglerTilgangPage />;
  }
  if (!isLoading && organisasjoner.every((org) => org.underenheter.length === 0)) {
    return <TilgangKunKOMMPage />;
  }
  return <Outlet />;
}

function V2Suspense() {
  return (
    <Suspense
      fallback={
        <VStack align="center" padding="space-32">
          <Loader size="large" title="Laster" />
        </VStack>
      }
    >
      <Outlet />
    </Suspense>
  );
}

function LoginGate() {
  const { authenticated, error, isLoading } = useSession();
  if (isLoading) {
    return (
      <VStack align="center" gap="space-4" padding="space-32">
        <Loader size="large" title="Sjekker innlogging" />
        <BodyShort>Sjekker innlogging …</BodyShort>
      </VStack>
    );
  }
  if (error || !authenticated) {
    return <LoginRequiredPage />;
  }
  return <Outlet />;
}

export default function App() {
  return (
    <>
      <ScrollToTop />
      <Routes>
        <Route path="/" element={<LandingPage />} />
        <Route path="/ekspertbistand" element={<LandingPage />} />
        <Route element={<LoginGate />}>
          <Route element={<OrganisasjonerGate />}>
            <Route path={SOKNADER_PATH} element={<SoknaderPage />} />
            <Route path="/skjema" element={<Navigate to="/skjema/start" replace />} />
            <Route path="/skjema/start" element={<SoknadPage />} />
            <Route path="/skjema/:id/kvittering" element={<KvitteringPage />} />
            {isFeatureEnabled("EKSPERTBISTAND_V2") && (
              <Route path="/v2" element={<V2Suspense />}>
                <Route index element={<Navigate to="/v2/soknader" replace />} />
                <Route path="soknader" element={<SoknaderV2Page />} />
                <Route path="skjema" element={<Navigate to="/v2/skjema/start" replace />} />
                <Route path="skjema/start" element={<SoknadV2Page />} />
                <Route path="skjema/:id/kvittering" element={<KvitteringV2Page />} />
                <Route path="skjema/:id/vedtak" element={<VedtakV2Page />} />
                <Route path="skjema/:id/avsluttet" element={<AvsluttetSoknadV2Page />} />
                <Route path="tilskuddsbrev/:tilsagnNummer" element={<TilskuddsbrevV2Page />} />
                {isFeatureEnabled("EKSPERTBISTAND_SAKSBEHANDLING_BETA") && (
                  <>
                    <Route path="skjema/:id/sluttrapport" element={<SluttrapportV2Page />} />
                    <Route path="skjema/:id/refusjon" element={<SokRefusjonV2Page />} />
                    <Route
                      path="skjema/:id/refusjon/:refusjonskravId/forhandsvarsel/svar"
                      element={<ForhandsvarselSvarV2Page />}
                    />
                  </>
                )}
                <Route path="skjema/ny" element={<SkjemaV2Layout nyttUtkast />}>
                  <Route path="steg-1" element={<SkjemaV2Steg1Page />} />
                  <Route path="" element={<Navigate to="steg-1" replace />} />
                </Route>
                <Route path="skjema/:id" element={<SkjemaV2Layout />}>
                  <Route path="steg-1" element={<SkjemaV2Steg1Page />} />
                  <Route path="steg-2" element={<SkjemaV2Steg2Page />} />
                  <Route path="steg-3" element={<SkjemaV2Steg3Page />} />
                  <Route path="oppsummering" element={<OppsummeringV2Page />} />
                  <Route path="" element={<UtkastV2StartSteg />} />
                </Route>
              </Route>
            )}
            <Route path="/tilskuddsbrev/:tilsagnNummer" element={<TilskuddsbrevPage />} />
            {isFeatureEnabled("EKSPERTBISTAND_SAKSBEHANDLING_BETA") && (
              <Route path="/skjema/:id/sluttrapport" element={<SluttrapportPage />} />
            )}
            {isFeatureEnabled("EKSPERTBISTAND_SAKSBEHANDLING_BETA") && (
              <Route path="/skjema/:id/refusjon" element={<SokRefusjonPage />} />
            )}
            <Route path="/skjema/ny" element={<SkjemaDraftRoute nyttUtkast />}>
              <Route path="steg-1" element={<SkjemaSteg1Page />} />
              <Route path="" element={<Navigate to="steg-1" replace />} />
            </Route>
            <Route path="/skjema/:id" element={<SkjemaDraftRoute />}>
              <Route path="steg-1" element={<SkjemaSteg1Page />} />
              <Route path="steg-2" element={<SkjemaSteg2Page />} />
              <Route path="steg-3" element={<SkjemaSteg3Page />} />
              <Route path="oppsummering" element={<OppsummeringPage />} />
              <Route path="" element={<UtkastStartSteg />} />
            </Route>
            <Route path="/health" element={<HealthPage />} />
          </Route>
        </Route>
        <Route path="*" element={<Navigate to="/" replace />} />
      </Routes>
    </>
  );
}
