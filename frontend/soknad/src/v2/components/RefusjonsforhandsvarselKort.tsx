import { useState } from "react";
import { Link as RouterLink } from "react-router";
import { ArrowRedoIcon, FilePdfIcon } from "@navikt/aksel-icons";
import {
  Alert,
  BodyLong,
  BodyShort,
  Button,
  ExpansionCard,
  Heading,
  Link,
  VStack,
} from "@navikt/ds-react";
import { PdfForhandsvisning } from "./pdf";
import { usePdf } from "../hooks/usePdf";
import { formatSubmittedDate } from "./summaryFormatters";
import {
  refusjonsforhandsvarselBrevPath,
  refusjonsforhandsvarselVedleggPath,
  type Refusjonsforhandsvarsel,
} from "../api/refusjonsforhandsvarsel";

const formatSvarfrist = (dato: string | null) => {
  if (!dato) return "Svarfrist er ikke oppgitt.";
  const date = new Date(`${dato.slice(0, 10)}T00:00:00Z`);
  if (Number.isNaN(date.getTime())) return `Svarfrist: ${dato}`;
  const formatert = new Intl.DateTimeFormat("nb-NO", {
    day: "numeric",
    month: "long",
    year: "numeric",
    timeZone: "UTC",
  }).format(date);
  return `Svarfrist: ${formatert}`;
};

export function RefusjonsforhandsvarselKort({
  soknadId,
  refusjonskravId,
  forhandsvarsel,
}: {
  soknadId: string;
  refusjonskravId: string;
  forhandsvarsel: Refusjonsforhandsvarsel;
}) {
  const [apent, setApent] = useState(true);
  const brev = usePdf(
    apent && forhandsvarsel.id ? refusjonsforhandsvarselBrevPath(soknadId, refusjonskravId) : null,
    "Forhåndsvarsel om mulig avslag på refusjonskrav.pdf"
  );
  const harSvar = forhandsvarsel.svar !== null;

  if (!forhandsvarsel.id) return null;

  return (
    <ExpansionCard
      size="small"
      aria-label="Forhåndsvarsel om mulig avslag på refusjonskravet"
      open={apent}
      onToggle={setApent}
    >
      <ExpansionCard.Header>
        <div>
          <ExpansionCard.Title as="h2" size="small">
            Forhåndsvarsel om mulig avslag på refusjonskravet
          </ExpansionCard.Title>
          <ExpansionCard.Description>
            {formatSvarfrist(forhandsvarsel.svarfrist)}
          </ExpansionCard.Description>
        </div>
      </ExpansionCard.Header>
      <ExpansionCard.Content>
        <VStack gap="space-16">
          <BodyLong>
            Nav vurderer å avslå refusjonskravet. Du kan sende nye opplysninger så lenge
            svarmuligheten er åpen.
          </BodyLong>
          <div>
            <Heading level="3" size="small" spacing>
              Forhåndsvarsel
            </Heading>
            {brev.error ? (
              <Alert variant="error" role="alert">
                Kunne ikke hente forhåndsvarselet akkurat nå. Prøv igjen senere.
              </Alert>
            ) : brev.fil ? (
              <PdfForhandsvisning fil={brev.fil} bredde={240} />
            ) : (
              <BodyShort aria-live="polite">
                {brev.isLoading
                  ? "Laster forhåndsvarselet …"
                  : "Forhåndsvarselet er ikke tilgjengelig."}
              </BodyShort>
            )}
          </div>

          {harSvar && forhandsvarsel.svar && (
            <div>
              <Heading level="3" size="small" spacing>
                Nye opplysninger sendt inn
              </Heading>
              <BodyShort>
                Sendt inn {formatSubmittedDate(forhandsvarsel.svar.innsendtTidspunkt)}
              </BodyShort>
              <BodyLong style={{ whiteSpace: "pre-line" }}>{forhandsvarsel.svar.tekst}</BodyLong>
              {forhandsvarsel.svar.vedlegg.length > 0 && (
                <VStack gap="space-8" as="ul">
                  {forhandsvarsel.svar.vedlegg.map((vedlegg) => (
                    <li key={vedlegg.id}>
                      <Link
                        href={refusjonsforhandsvarselVedleggPath(
                          soknadId,
                          refusjonskravId,
                          vedlegg.id
                        )}
                        download={vedlegg.filnavn}
                        inlineText
                      >
                        <FilePdfIcon aria-hidden /> {vedlegg.filnavn}
                      </Link>
                    </li>
                  ))}
                </VStack>
              )}
            </div>
          )}

          {!harSvar && forhandsvarsel.kanSvare ? (
            <Button
              as={RouterLink}
              to={`/v2/skjema/${soknadId}/refusjon/${encodeURIComponent(refusjonskravId)}/forhandsvarsel/svar`}
              variant="secondary"
              icon={<ArrowRedoIcon aria-hidden />}
            >
              Send nye opplysninger
            </Button>
          ) : !harSvar ? (
            <Alert variant="info">
              Svarmuligheten er lukket. Du kan ikke sende inn nye opplysninger på dette
              forhåndsvarselet.
            </Alert>
          ) : null}
        </VStack>
      </ExpansionCard.Content>
    </ExpansionCard>
  );
}
