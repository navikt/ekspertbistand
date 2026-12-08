import { useRef, useState, type FormEvent } from "react";
import { Link as RouterLink, Navigate, useNavigate, useParams } from "react-router";
import useSWR from "swr";
import {
  Alert,
  BodyLong,
  BodyShort,
  Button,
  FileUpload,
  Heading,
  Loader,
  Textarea,
  VStack,
  type FileAccepted,
  type FileObject,
  type FileRejected,
} from "@navikt/ds-react";
import { PaperplaneIcon } from "@navikt/aksel-icons";
import { HttpError, resolveApiError } from "../../utils/http";
import DecoratedPage from "../components/DecoratedPage";
import { BackLink } from "../components/BackLink";
import { formatDate } from "../components/summaryFormatters";
import {
  fetchRefusjonsforhandsvarsel,
  refusjonsforhandsvarselPath,
  sendRefusjonsforhandsvarselSvar,
} from "../api/refusjonsforhandsvarsel";

const MAX_FILES = 5;
const MAX_FILE_SIZE_BYTES = 10 * 1024 * 1024;
const MAX_TEXT_LENGTH = 4000;

type SubmitError = { message: string; conflict: boolean };

export default function ForhandsvarselSvarPage() {
  const { id, refusjonskravId } = useParams<{ id: string; refusjonskravId: string }>();
  const navigate = useNavigate();
  const textareaRef = useRef<HTMLTextAreaElement>(null);
  const path = id && refusjonskravId ? refusjonsforhandsvarselPath(id, refusjonskravId) : null;
  const {
    data: forhandsvarsel,
    error: fetchError,
    isLoading,
    mutate,
  } = useSWR(path, fetchRefusjonsforhandsvarsel);
  const [tekst, setTekst] = useState("");
  const [acceptedFiles, setAcceptedFiles] = useState<File[]>([]);
  const [fileError, setFileError] = useState<string | null>(null);
  const [textError, setTextError] = useState<string | null>(null);
  const [submitError, setSubmitError] = useState<SubmitError | null>(null);
  const [statusRefreshError, setStatusRefreshError] = useState<string | null>(null);
  const [statusNeedsRefresh, setStatusNeedsRefresh] = useState(false);
  const [isRefreshingStatus, setIsRefreshingStatus] = useState(false);
  const [isSubmitting, setIsSubmitting] = useState(false);
  const clearNonConflictError = () =>
    setSubmitError((previous) => (previous?.conflict ? previous : null));

  const refreshStatus = async () => {
    setIsRefreshingStatus(true);
    try {
      await mutate();
      setStatusRefreshError(null);
      setStatusNeedsRefresh(false);
    } catch {
      setStatusNeedsRefresh(true);
      setStatusRefreshError(
        "Kunne ikke hente oppdatert svarstatus. Teksten og vedleggene er beholdt. Oppdater status før du prøver igjen."
      );
    } finally {
      setIsRefreshingStatus(false);
    }
  };

  const onSelect = (selected: FileObject[]) => {
    const accepted = selected
      .filter((file): file is FileAccepted => !file.error)
      .map((file) => file.file);
    const rejected = selected.filter((file): file is FileRejected => file.error);
    const valid: File[] = [];
    const invalid: string[] = [];

    accepted.forEach((file) => {
      const isPdf =
        file.name.toLowerCase().endsWith(".pdf") && (!file.type || file.type === "application/pdf");
      if (!isPdf) {
        invalid.push(`${file.name}: filen må være PDF`);
      } else if (file.size > MAX_FILE_SIZE_BYTES) {
        invalid.push(`${file.name}: filen kan ikke være større enn 10 MB`);
      } else {
        valid.push(file);
      }
    });

    const remainingSlots = Math.max(0, MAX_FILES - acceptedFiles.length);
    const acceptedInThisSelection = valid.slice(0, remainingSlots);
    const tooManyFiles = valid.length > remainingSlots;
    setAcceptedFiles((previous) => [...previous, ...acceptedInThisSelection]);
    setFileError(
      [
        ...rejected.map((file) => `${file.file.name}: ${file.reasons.join(", ")}`),
        ...invalid,
        ...(tooManyFiles ? [`Du kan laste opp maksimalt ${MAX_FILES} PDF-filer.`] : []),
      ].join("\n") || null
    );
    clearNonConflictError();
  };

  const removeFile = (file: File) => {
    setAcceptedFiles((previous) => previous.filter((item) => item !== file));
    setFileError(null);
  };

  const handleSubmit = async (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    if (!id || !refusjonskravId || !forhandsvarsel?.kanSvare || isSubmitting) return;

    const trimmedText = tekst.trim();
    const validationError =
      trimmedText.length === 0
        ? "Skriv inn nye opplysninger."
        : trimmedText.length > MAX_TEXT_LENGTH
          ? `Teksten kan ikke være lengre enn ${MAX_TEXT_LENGTH} tegn.`
          : null;
    setTextError(validationError);
    setSubmitError(null);
    if (fileError) {
      setSubmitError({
        message: "Rett filfeilene før du sender inn opplysningene.",
        conflict: false,
      });
    }
    if (validationError) {
      textareaRef.current?.focus();
    }
    if (validationError || fileError) {
      return;
    }

    const formData = new FormData();
    formData.append("tekst", trimmedText);
    acceptedFiles.forEach((file) => formData.append("filer", file));

    setIsSubmitting(true);
    try {
      await sendRefusjonsforhandsvarselSvar(id, refusjonskravId, formData);
      void mutate();
      navigate(`/v2/skjema/${id}/vedtak`, {
        state: { forhandsvarselSvarSendtInn: true },
      });
    } catch (error) {
      const conflict = error instanceof HttpError && error.status === 409;
      setSubmitError({
        message: conflict
          ? error.message
          : resolveApiError(
              error,
              "Kunne ikke sende inn de nye opplysningene. Teksten og vedleggene er beholdt i skjemaet. Prøv igjen."
            ).message,
        conflict,
      });
      if (conflict) {
        setStatusNeedsRefresh(true);
        await refreshStatus();
      }
    } finally {
      setIsSubmitting(false);
    }
  };

  if (!id || !refusjonskravId) return <Navigate to="/v2/soknader" replace />;

  const tilbakeUrl = `/v2/skjema/${id}/vedtak`;

  if (isLoading) {
    return (
      <DecoratedPage>
        <VStack align="center" gap="space-4" padding="space-32">
          <Loader size="large" title="Laster svarmuligheten" />
          <BodyShort>Laster svarmuligheten …</BodyShort>
        </VStack>
      </DecoratedPage>
    );
  }

  if (!forhandsvarsel?.id && !submitError) {
    return (
      <DecoratedPage>
        <VStack gap="space-24">
          <BackLink to={tilbakeUrl}>Tilbake til vedtaket</BackLink>
          <Alert variant="error" role="alert">
            Kunne ikke hente forhåndsvarselet. Gå tilbake til vedtakssiden og kontroller statusen.
          </Alert>
        </VStack>
      </DecoratedPage>
    );
  }

  const harAlleredeSvart = Boolean(forhandsvarsel?.svar);
  const konfliktViserSkjema = submitError?.conflict === true;
  const visSkjema = Boolean(forhandsvarsel?.kanSvare) || konfliktViserSkjema;
  const feilVedStatusoppdatering =
    statusRefreshError ??
    (fetchError && (forhandsvarsel?.id || submitError)
      ? "Kunne ikke hente oppdatert svarstatus. Teksten og vedleggene er beholdt. Oppdater status før du prøver igjen."
      : null);

  return (
    <DecoratedPage>
      <VStack gap="space-24" data-aksel-template="form-summarypage-v5">
        <BackLink to={tilbakeUrl}>Tilbake til vedtaket</BackLink>

        <Heading level="1" size="xlarge">
          Send nye opplysninger
        </Heading>

        <BodyLong>
          Du kan sende Nav opplysninger om refusjonskravet. Svarfristen er{" "}
          {forhandsvarsel?.svarfrist ? formatDate(forhandsvarsel.svarfrist) : "ikke oppgitt"}. Du
          kan også svare etter fristen så lenge svarmuligheten er åpen.
        </BodyLong>

        {harAlleredeSvart ? (
          <Alert variant="info">
            Du har allerede sendt inn opplysninger. Se svaret på vedtakssiden.
          </Alert>
        ) : !visSkjema ? (
          <Alert variant="info">
            Svarmuligheten er lukket. Du kan ikke sende inn nye opplysninger på dette
            forhåndsvarselet. Se status på vedtakssiden.
          </Alert>
        ) : (
          <>
            <Alert variant="warning">
              <Heading level="2" size="xsmall" spacing>
                Unngå sensitive personopplysninger
              </Heading>
              Ikke skriv sensitive opplysninger om den ansatte, for eksempel diagnose eller
              familieforhold.
            </Alert>

            {submitError && (
              <Alert variant="error" role="alert">
                {submitError.message}
                {submitError.conflict && (
                  <VStack gap="space-8" align="start">
                    <BodyShort>
                      Teksten og vedleggene er beholdt i skjemaet. Oppdater status før du prøver
                      igjen.
                    </BodyShort>
                    <Button
                      type="button"
                      variant="tertiary"
                      loading={isRefreshingStatus}
                      onClick={() => void refreshStatus()}
                    >
                      Oppdater svarstatus
                    </Button>
                  </VStack>
                )}
              </Alert>
            )}
            {feilVedStatusoppdatering && (
              <Alert variant="error" role="alert">
                {feilVedStatusoppdatering}
                {!submitError?.conflict && (
                  <Button
                    type="button"
                    variant="tertiary"
                    loading={isRefreshingStatus}
                    onClick={() => void refreshStatus()}
                  >
                    Oppdater svarstatus
                  </Button>
                )}
              </Alert>
            )}

            <form onSubmit={handleSubmit} noValidate>
              <VStack gap="space-24">
                <Textarea
                  ref={textareaRef}
                  id="nyeOpplysninger"
                  label="Nye opplysninger"
                  description="Skriv det du mener Nav bør vite om refusjonskravet."
                  value={tekst}
                  onChange={(event) => {
                    setTekst(event.target.value);
                    setTextError(null);
                    clearNonConflictError();
                  }}
                  maxLength={MAX_TEXT_LENGTH}
                  error={textError ?? undefined}
                  aria-invalid={textError ? true : undefined}
                />
                <BodyShort id="nyeOpplysninger-teller" aria-live="polite">
                  {tekst.length} av {MAX_TEXT_LENGTH} tegn
                </BodyShort>

                <VStack gap="space-16">
                  <FileUpload>
                    <FileUpload.Dropzone
                      label="Legg ved dokumenter (valgfritt)"
                      description="Kun PDF-filer. Maks 5 filer og 10 MB per fil."
                      accept=".pdf,application/pdf"
                      maxSizeInBytes={MAX_FILE_SIZE_BYTES}
                      multiple
                      fileLimit={{ max: MAX_FILES, current: acceptedFiles.length }}
                      onSelect={onSelect}
                      error={fileError ?? undefined}
                    />
                  </FileUpload>

                  {acceptedFiles.length > 0 && (
                    <VStack gap="space-8" as="ul">
                      {acceptedFiles.map((file, index) => (
                        <FileUpload.Item
                          key={`${file.name}-${file.size}-${index}`}
                          as="li"
                          file={file}
                          button={{
                            action: "delete",
                            onClick: () => removeFile(file),
                          }}
                        />
                      ))}
                    </VStack>
                  )}
                  {acceptedFiles.length === MAX_FILES && (
                    <Alert variant="info" inline>
                      Du kan ikke legge ved flere enn {MAX_FILES} PDF-filer.
                    </Alert>
                  )}
                </VStack>

                <Button
                  type="submit"
                  variant="primary"
                  icon={<PaperplaneIcon aria-hidden />}
                  iconPosition="right"
                  loading={isSubmitting}
                  disabled={
                    !forhandsvarsel?.kanSvare ||
                    statusNeedsRefresh ||
                    Boolean(fetchError) ||
                    isSubmitting
                  }
                >
                  Send inn
                </Button>
              </VStack>
            </form>
          </>
        )}

        <Button as={RouterLink} to={tilbakeUrl} variant="tertiary">
          Tilbake til vedtaket
        </Button>
      </VStack>
    </DecoratedPage>
  );
}
