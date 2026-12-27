import { useTranslation } from 'react-i18next';
import { PublicPageHeader } from '@/components/public/PublicPageHeader';
import { PartnersSection } from '@/components/public/PartnersSection';

export default function Partners() {
    const { t } = useTranslation('common');

    return (
        <div className="max-w-7xl mx-auto">
            <PublicPageHeader
                title={t('partners.title')}
                intro={t('partners.subtitle')}
                align="center"
                className="mb-8"
            />

            <PartnersSection showHeading={false} />
        </div>
    );
}
