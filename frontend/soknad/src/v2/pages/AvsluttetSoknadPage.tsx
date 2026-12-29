import { useMemo, useState } from "react";
import { Navigate, useParams } from "react-router";
import { ArrowRedoIcon } from "@navikt/aksel-icons";
import {
  Alert,
  Bleed,
  Box,
  ExpansionCard,
  Heading,
  HStack,
  Loader,
  Skeleton,
  VStack,
} from "@navikt/ds-react";
import useSWR from "swr";
import DecoratedPage from "../components/DecoratedPage";
import { ApplicationPictogram } from "../components/ApplicationPictogram";
import { BackLink } from "../components/BackLink";
import { Nokkeldata, type NokkeldataRad } from "../components/Nokkeldata";
import { SoknadSendtInnKort } from "../components/SoknadSendtInnKort";
import { PdfForhandsvisning } from "../components/pdf";
import { A4_FORHOLD } from "../components/pdf/types";
import { formatSubmittedDateOrNull } from "../components/summaryFormatters";
import type { AvsluttetArsak } from "../features/avsluttUtenVedtak/avsluttUtenVedtak";
import { draftDtoToInputs, type DraftDto } from "../features/soknad/payload";
import { useAvsluttetSoknad, useAvsluttetSoknadBrev } from "../hooks/useAvsluttetSoknad";
import { EKSPERTBISTAND_API_PATH, SOKNADER_PATH } from "../utils/constants";

const MINIATYR_BREDDE = 240;

const ARSAK: Record<
  AvsluttetArsak,
  { status: string; kortTittel: string; bakgrunn: "warning-moderate" | "danger-moderate" }
> = {
  SOKNAD_TRUKKET: {
    status: "Søknad trukket tilbake",
    kortTittel: "Nav har registrert at søknaden er trukket tilbake.",
    bakgrunn: "warning-moderate",
  },
  SOKNAD_AVVIST: {
    status: "Søknad avvist",
    kortTittel: "Nav har avvist søknaden",
    bakgrunn: "danger-moderate",
  },
};

export default function AvsluttetSoknadPage() {
  const { id } = useParams<{ id: string }>();
  const {
    data: draft,
    error: soknadError,
    isLoading: soknadLoading,
  } = useSWR<DraftDto | null>(id ? `${EKSPERTBISTAND_API_PATH}/${id}` : null);
  const { avsluttet, error: avsluttetError, isLoading: avsluttetLoading } = useAvsluttetSoknad(id);
  const [brevApent, setBrevApent] = useState(false);
  const brev = useAvsluttetSoknadBrev(id, avsluttet?.arsak, brevApent);

  const soknad = useMemo(() => (draft ? draftDtoToInputs(draft) : null), [draft]);
  const innsendtTekst = formatSubmittedDateOrNull(
    draft?.innsendtTidspunkt ?? draft?.opprettetTidspunkt
  );

  if (id && avsluttet === null) {
    return <Navigate to={`/v2/skjema/${id}/kvittering`} replace />;
  }

  const error = avsluttetError ?? soknadError;

  return (
    <DecoratedPage>
      <VStack gap="space-12">
        <Bleed asChild marginInline={{ lg: "space-128" }}>
          <Box
            width={{ xs: "64px", lg: "96px" }}
            height={{ xs: "64px", lg: "96px" }}
            asChild
            position={{ xs: "relative", lg: "absolute" }}
          >
            <ApplicationPictogram />
          </Box>
        </Bleed>
        <Heading level="1" size="xlarge">
          Tilskudd til ekspertbistand
        </Heading>
      </VStack>

      <BackLink to={SOKNADER_PATH}>Tilbake til oversikt</BackLink>

      {(avsluttetLoading || soknadLoading) && (
        <Box aria-live="polite">
          <Loader size="large" title="Laster søknaden" />
        </Box>
      )}

      {error && (
        <Alert variant="error" role="alert">
          {error instanceof Error ? error.message : "Kunne ikke hente søknaden akkurat nå."}
        </Alert>
      )}

      {id && avsluttet && !error && !soknadLoading && (
        <VStack gap="space-24">
          <Box background={ARSAK[avsluttet.arsak].bakgrunn} padding="space-24">
            <Heading level="2" size="large" align="center">
              {ARSAK[avsluttet.arsak].status}
            </Heading>
          </Box>

          <Nokkeldata
            rader={
              [
                ["Deltaker", avsluttet.deltakerNavn],
                ["Ekspert", soknad?.ekspert.navn],
                ["Arbeidsgiver", avsluttet.virksomhetsnavn],
                ["Søkt beløp", avsluttet.soknadssum && `${avsluttet.soknadssum} kr`],
              ] satisfies NokkeldataRad[]
            }
          />

          <VStack gap="space-16">
            <ExpansionCard
              size="small"
              aria-label={ARSAK[avsluttet.arsak].kortTittel}
              open={brevApent}
              onToggle={setBrevApent}
            >
              <ExpansionCard.Header>
                <HStack wrap={false} gap="space-16" align="center">
                  <ArrowRedoIcon aria-hidden fontSize="2rem" />
                  <div>
                    <ExpansionCard.Title as="h2" size="small">
                      {ARSAK[avsluttet.arsak].kortTittel}
                    </ExpansionCard.Title>
                    <ExpansionCard.Description>{avsluttet.dato}</ExpansionCard.Description>
                  </div>
                </HStack>
              </ExpansionCard.Header>
              <ExpansionCard.Content>
                {brev.error ? (
                  <Alert variant="error" role="alert">
                    Kunne ikke hente brevet akkurat nå. Prøv igjen senere.
                  </Alert>
                ) : brev.fil ? (
                  <PdfForhandsvisning fil={brev.fil} bredde={MINIATYR_BREDDE} />
                ) : (
                  <Skeleton
                    variant="rectangle"
                    width={MINIATYR_BREDDE}
                    height={MINIATYR_BREDDE * A4_FORHOLD}
                  />
                )}
              </ExpansionCard.Content>
            </ExpansionCard>

            {soknad && (
              <SoknadSendtInnKort soknad={soknad} saksnummer={id} innsendtTekst={innsendtTekst} />
            )}
          </VStack>
        </VStack>
      )}
    </DecoratedPage>
  );
}
