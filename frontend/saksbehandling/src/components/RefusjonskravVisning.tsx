import {
  BodyLong,
  BodyShort,
  Box,
  Heading,
  HGrid,
  LocalAlert,
  Loader,
  VStack,
} from "@navikt/ds-react";
import { useKontonummer } from "../hooks/useKontonummer";
import type { RefusjonStatusDto } from "../hooks/useRefusjon";
import { formatKroner } from "../utils/belop";
import { SAKSBEHANDLING_REFUSJON_VEDLEGG_URL } from "../utils/constants";
import type { HttpError } from "../utils/http";
import { PdfForhandsvisningListe } from "./pdf";

type RefusjonskravVisningProps = {
  sakId: string;
  refusjon: RefusjonStatusDto | null;
  innvilgetBelop: number | null;
  tiltaksperiode: string | null;
  orgnr: string;
  error?: HttpError;
  isLoading: boolean;
};

function formatKontonummer(kontonummer: string) {
  return /^\d{11}$/.test(kontonummer)
    ? `${kontonummer.slice(0, 4)} ${kontonummer.slice(4, 6)} ${kontonummer.slice(6)}`
    : kontonummer;
}

function Utbetalingsgrunnlag({
  innvilgetBelop,
  tiltaksperiode,
  orgnr,
}: Pick<RefusjonskravVisningProps, "innvilgetBelop" | "tiltaksperiode" | "orgnr">) {
  const { kontonummer, isLoading, error } = useKontonummer(orgnr);
  const kontotekst = isLoading
    ? "Henter kontonummer …"
    : error
      ? "Kunne ikke hente kontonummer."
      : kontonummer
        ? formatKontonummer(kontonummer)
        : "Ikke registrert";
  return (
    <VStack gap="space-16">
      {innvilgetBelop !== null && (
        <BodyShort weight="semibold">{formatKroner(innvilgetBelop)} satt av</BodyShort>
      )}
      {tiltaksperiode && (
        <VStack gap="space-2">
          <BodyShort size="small">Tiltaksperiode:</BodyShort>
          <BodyShort size="small">{tiltaksperiode}</BodyShort>
        </VStack>
      )}
      <VStack gap="space-2">
        <BodyShort size="small">Kontonummer:</BodyShort>
        <BodyShort size="small">{kontotekst}</BodyShort>
        {kontonummer && !isLoading && !error && (
          <BodyShort size="small">Registrert for utbetalinger fra Nav</BodyShort>
        )}
      </VStack>
    </VStack>
  );
}

function feilmelding(error: HttpError) {
  switch (error.status) {
    case 403:
      return "Du har ikke tilgang til å se refusjonskravet for denne saken.";
    case 404:
      return "Vi fant ikke saken. Last inn siden på nytt og prøv igjen.";
    case 503:
      return "Tjenesten er midlertidig utilgjengelig. Prøv igjen om litt.";
    default:
      return "Noe gikk galt. Prøv igjen senere.";
  }
}

function formatDato(opprettet: string) {
  return new Intl.DateTimeFormat("nb-NO", {
    dateStyle: "long",
    timeStyle: "short",
  }).format(new Date(opprettet));
}

export default function RefusjonskravVisning({
  sakId,
  refusjon,
  innvilgetBelop,
  tiltaksperiode,
  orgnr,
  error,
  isLoading,
}: RefusjonskravVisningProps) {
  if (isLoading) return <Loader size="medium" title="Laster refusjonskrav" />;
  if (error) {
    return (
      <LocalAlert status="error">
        <LocalAlert.Header>
          <LocalAlert.Title>Kunne ikke hente refusjonskravet</LocalAlert.Title>
        </LocalAlert.Header>
        <LocalAlert.Content>{feilmelding(error)}</LocalAlert.Content>
      </LocalAlert>
    );
  }
  if (!refusjon) return <BodyLong>Arbeidsgiver har ikke sendt inn refusjonskrav ennå.</BodyLong>;
  const grunnlag = (
    <Utbetalingsgrunnlag
      innvilgetBelop={innvilgetBelop}
      tiltaksperiode={tiltaksperiode}
      orgnr={orgnr}
    />
  );
  if (refusjon.status === "NY_INNSENDING_KREVES") {
    return (
      <Box padding="space-16">
        <VStack gap="space-40">
          {grunnlag}
          <Box padding="space-24" borderWidth="1" borderColor="neutral-subtle" borderRadius="8">
            <VStack gap="space-16">
              <Heading level="2" size="small">
                Ingen refusjonskrav til behandling
              </Heading>
              <BodyShort>Venter på at arbeidsgiver sender inn et nytt refusjonskrav.</BodyShort>
            </VStack>
          </Box>
        </VStack>
      </Box>
    );
  }

  const vedlegg = refusjon.vedlegg.map((fil) => ({
    url: `${SAKSBEHANDLING_REFUSJON_VEDLEGG_URL(sakId, fil.id)}?visning=forhandsvisning`,
    filnavn: fil.filnavn,
    storrelse: fil.storrelse,
  }));

  return (
    <Box padding="space-16">
      <VStack gap="space-24">
        {grunnlag}
        <Heading level="2" size="small">
          Refusjonskrav
        </Heading>

        <HGrid columns="repeat(auto-fit, minmax(min(100%, 220px), 1fr))" gap="space-16">
          <VStack gap="space-4">
            <BodyShort weight="semibold">Beløp</BodyShort>
            <BodyShort>{formatKroner(refusjon.belopKroner)}</BodyShort>
          </VStack>
          <VStack gap="space-4">
            <BodyShort weight="semibold">Sendt inn</BodyShort>
            <BodyShort>{formatDato(refusjon.opprettet)}</BodyShort>
          </VStack>
        </HGrid>

        <VStack gap="space-8">
          <Heading level="3" size="xsmall">
            Vedlegg
          </Heading>
          {refusjon.vedlegg.length === 0 ? (
            <BodyShort>Ingen vedlegg.</BodyShort>
          ) : (
            <PdfForhandsvisningListe filer={vedlegg} />
          )}
        </VStack>
      </VStack>
    </Box>
  );
}
