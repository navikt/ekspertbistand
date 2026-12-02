import { useState } from "react";
import { ArrowRedoIcon } from "@navikt/aksel-icons";
import { Alert, BodyShort, ExpansionCard, HStack, Skeleton, VStack } from "@navikt/ds-react";
import type { Refusjonsvedtak } from "../hooks/useRefusjonsvedtak";
import { usePdf } from "../hooks/usePdf";
import { EKSPERTBISTAND_REFUSJON_BREVUTKAST_PATH } from "../utils/constants";
import { PdfForhandsvisning } from "./pdf";
import { A4_FORHOLD } from "./pdf/types";
import { formatCurrency, formatSubmittedDate } from "./summaryFormatters";

const TITTEL = "Dere har fått godkjent refusjonskrav";
const MINIATYR_BREDDE = 240;

export function RefusjonskravGodkjentKort({
  soknadId,
  vedtak,
}: {
  soknadId: string;
  vedtak: Refusjonsvedtak;
}) {
  const [apen, setApen] = useState(false);
  const brev = usePdf(
    apen ? EKSPERTBISTAND_REFUSJON_BREVUTKAST_PATH(soknadId) : null,
    "Vedtak - refusjon.pdf"
  );

  return (
    <ExpansionCard size="small" aria-label={TITTEL} open={apen} onToggle={setApen}>
      <ExpansionCard.Header>
        <HStack wrap={false} gap="space-16" align="center">
          <ArrowRedoIcon aria-hidden fontSize="2rem" />
          <div>
            <ExpansionCard.Title as="h2" size="small">
              {TITTEL}
            </ExpansionCard.Title>
            <ExpansionCard.Description>
              {formatSubmittedDate(vedtak.vedtaksdato)}
            </ExpansionCard.Description>
          </div>
        </HStack>
      </ExpansionCard.Header>
      <ExpansionCard.Content>
        <VStack gap="space-16">
          {vedtak.utfall === "GODKJENN_REDUSERT" && (
            <BodyShort>Refusjonskravet er godkjent med redusert beløp.</BodyShort>
          )}
          <BodyShort>
            Godkjent beløp: <strong>{formatCurrency(vedtak.godkjentBelopKroner)}</strong>
          </BodyShort>
          <Alert variant="info" size="small">
            Brevet er et utkast. Endelig brevtekst er ikke klar.
          </Alert>
          {brev.error ? (
            <Alert variant="error" role="alert">
              Kunne ikke hente brevutkastet. Prøv å laste siden på nytt.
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
        </VStack>
      </ExpansionCard.Content>
    </ExpansionCard>
  );
}
