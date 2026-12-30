export type SetPiece = 'kick' | 'phase' | 'scrum' | 'lineout' | 'ruck' | 'maul' | 'try' | 'conv';

export type MilestoneStatus = 'done' | 'current' | 'next';

export interface Milestone {
    id: string;
    date: string;
    setPiece: SetPiece;
    status: MilestoneStatus;
    title: {
        en: string;
        ms: string;
    };
    text: {
        en: string;
        ms: string;
    };
}

export interface Journey {
    id: string;
    title: {
        en: string;
        ms: string;
    };
    period: {
        en: string;
        ms: string;
    };
    goal: {
        en: string;
        ms: string;
    };
    milestones: Milestone[];
}

export interface RoadmapItem {
    title: {
        en: string;
        ms: string;
    };
    testing?: boolean;
}

export interface Roadmap {
    now: RoadmapItem[];
    next: RoadmapItem[];
    later: RoadmapItem[];
}

export const JOURNEY_1: Journey = {
    id: 'build-to-launch',
    title: {
        en: 'Build to launch',
        ms: 'Bina hingga pelancaran',
    },
    period: {
        en: 'Nov 2025 – Oct 2026',
        ms: 'Nov 2025 – Okt 2026',
    },
    goal: {
        en: "We're live",
        ms: 'Kini dilancarkan',
    },
    milestones: [
        {
            id: 'first-build',
            date: 'Nov 2025',
            setPiece: 'kick',
            status: 'done',
            title: {
                en: 'First build',
                ms: 'Binaan pertama',
            },
            text: {
                en: 'Work starts on AthleticaOS: tournaments, teams, players and the first bracket generator.',
                ms: 'Kerja bermula untuk AthleticaOS: kejohanan, pasukan, pemain dan penjana braket pertama.',
            },
        },
        {
            id: 'dashboard-and-roles',
            date: 'Dec 2025',
            setPiece: 'phase',
            status: 'done',
            title: {
                en: 'Dashboard and roles',
                ms: 'Papan pemuka dan peranan',
            },
            text: {
                en: 'Organiser dashboard, role-based access and the first AthleticaOS branding.',
                ms: 'Papan pemuka penganjur, akses berasaskan peranan dan penjenamaan pertama AthleticaOS.',
            },
        },
        {
            id: 'first-tournament-tested',
            date: 'Jan 2026',
            setPiece: 'lineout',
            status: 'done',
            title: {
                en: 'First tournament tested',
                ms: 'Ujian kejohanan pertama',
            },
            text: {
                en: 'Putrajaya Super Rugby 2026 run through AthleticaOS, with results entered after the event.',
                ms: 'Putrajaya Super Rugby 2026 dikendalikan melalui AthleticaOS, dengan keputusan dimasukkan selepas acara.',
            },
        },
        {
            id: 'scoring-engine',
            date: 'Jan–Feb 2026',
            setPiece: 'scrum',
            status: 'done',
            title: {
                en: 'Scoring engine',
                ms: 'Enjin pemarkahan',
            },
            text: {
                en: 'Match scoring moves to the server so every screen shows the same score; faster tournament statistics.',
                ms: 'Pemarkahan perlawanan beralih ke pelayan supaya setiap skrin memaparkan skor yang sama; statistik kejohanan lebih pantas.',
            },
        },
        {
            id: 'staging-opens-for-testing',
            date: 'Mar 2026',
            setPiece: 'lineout',
            status: 'done',
            title: {
                en: 'Staging opens for testing',
                ms: 'Laman ujian dibuka kepada penganjur',
            },
            text: {
                en: 'Officials, team staff and a people directory, tested with organisers on our staging site.',
                ms: 'Pegawai perlawanan, staf pasukan dan direktori individu, diuji bersama penganjur di laman ujian kami.',
            },
        },
        {
            id: 'knockouts',
            date: 'Jun 2026',
            setPiece: 'phase',
            status: 'done',
            title: {
                en: 'Knockouts',
                ms: 'Peringkat kalah mati',
            },
            text: {
                en: 'Cup, Plate, Bowl and Shield brackets with automatic progression of winners and losers.',
                ms: 'Braket Cup, Plate, Bowl dan Shield dengan kemaraan automatik pemenang dan yang tewas.',
            },
        },
        {
            id: 'ready-for-real-competitions',
            date: 'Jul–Aug 2026',
            setPiece: 'phase',
            status: 'done',
            title: {
                en: 'Ready for real competitions',
                ms: 'Sedia untuk pertandingan sebenar',
            },
            text: {
                en: 'Unique match codes, discipline summaries, 16- and 32-team brackets, match timelines.',
                ms: 'Kod perlawanan unik, ringkasan disiplin, braket 16 dan 32 pasukan, garis masa perlawanan.',
            },
        },
        {
            id: 'privacy-first',
            date: 'Sep 2026',
            setPiece: 'ruck',
            status: 'done',
            title: {
                en: 'Privacy first',
                ms: 'Privasi diutamakan',
            },
            text: {
                en: 'Players identified by organiser registration numbers. Identity card numbers removed from the platform.',
                ms: 'Pemain dikenal pasti melalui nombor pendaftaran penganjur. Nombor kad pengenalan dikeluarkan daripada platform.',
            },
        },
        {
            id: '2026-johor-rugby-carnival',
            date: 'Sep 2026',
            setPiece: 'maul',
            status: 'done',
            title: {
                en: '2026 Johor Rugby Carnival',
                ms: '2026 Johor Rugby Carnival',
            },
            text: {
                en: 'A full test: several categories for men and women, several venues, and scoring without line-ups.',
                ms: 'Ujian penuh: pelbagai kategori lelaki dan wanita, pelbagai venue, dan pemarkahan tanpa senarai pemain.',
            },
        },
        {
            id: 'faster-for-everyone',
            date: 'Oct 2026',
            setPiece: 'ruck',
            status: 'done',
            title: {
                en: 'Faster for everyone',
                ms: 'Lebih pantas untuk semua',
            },
            text: {
                en: 'Players and teams directories load page by page: thousands of players in under half a second.',
                ms: 'Direktori pemain dan pasukan dimuatkan halaman demi halaman: ribuan pemain dalam masa kurang setengah saat.',
            },
        },
        {
            id: 'krfc-tpm-10s',
            date: '10–11 Oct 2026',
            setPiece: 'maul',
            status: 'done',
            title: {
                en: 'KRFC TPM 10s',
                ms: 'KRFC TPM 10s',
            },
            text: {
                en: 'Two days of live 10s rugby scored on AthleticaOS.',
                ms: 'Dua hari ragbi 10 sebelah secara langsung diskor menggunakan AthleticaOS.',
            },
        },
        {
            id: 'were-live',
            date: '14 Oct 2026',
            setPiece: 'try',
            status: 'done',
            title: {
                en: "We're live",
                ms: 'Kini dilancarkan',
            },
            text: {
                en: "www.athleticaos.com and app.athleticaos.com go live, hosted in Malaysia.",
                ms: 'www.athleticaos.com dan app.athleticaos.com mula beroperasi secara langsung, dihoskan di Malaysia.',
            },
        },
        {
            id: 'corporate-super-rugby-2026',
            date: '17 Oct 2026',
            setPiece: 'conv',
            status: 'done',
            title: {
                en: 'Corporate Super Rugby 2026',
                ms: 'Corporate Super Rugby 2026',
            },
            text: {
                en: 'The first competition concluded on the live platform.',
                ms: 'Pertandingan pertama yang selesai sepenuhnya di atas platform langsung.',
            },
        },
    ],
};

export const JOURNEY_2: Journey = {
    id: 'grow-the-audience',
    title: {
        en: 'Grow the audience',
        ms: 'Luaskan peminat',
    },
    period: {
        en: 'from 15 Oct 2026',
        ms: 'dari 15 Okt 2026',
    },
    goal: {
        en: 'One home for rugby in Malaysia',
        ms: 'Satu pusat ragbi di Malaysia',
    },
    milestones: [
        {
            id: 'phone-first-in-two-languages',
            date: 'Oct 2026',
            setPiece: 'scrum',
            status: 'done',
            title: {
                en: 'Phone-first, in two languages',
                ms: 'Mesra telefon, dalam dua bahasa',
            },
            text: {
                en: 'A site made for phones, in English and Bahasa Melayu.',
                ms: 'Laman yang direka untuk telefon, dalam Bahasa Inggeris dan Bahasa Melayu.',
            },
        },
        {
            id: 'calendar-and-matchday-home',
            date: 'Oct 2026',
            setPiece: 'phase',
            status: 'done',
            title: {
                en: 'Calendar and matchday home',
                ms: 'Kalendar dan laman hari perlawanan',
            },
            text: {
                en: "Live matches, today's fixtures and results in one place.",
                ms: 'Perlawanan langsung, jadual hari ini dan keputusan di satu tempat.',
            },
        },
        {
            id: '2026-national-7s',
            date: '13–15 Nov 2026',
            setPiece: 'maul',
            status: 'done',
            title: {
                en: '2026 National 7s',
                ms: '2026 National 7s',
            },
            text: {
                en: 'Three days of sevens on AthleticaOS.',
                ms: 'Tiga hari ragbi tujuh sebelah di AthleticaOS.',
            },
        },
        {
            id: 'e-certificates',
            date: 'Nov 2026',
            setPiece: 'phase',
            status: 'done',
            title: {
                en: 'E-certificates',
                ms: 'E-sijil',
            },
            text: {
                en: 'Digital certificates that anyone can check with a QR code.',
                ms: 'Sijil digital yang boleh disemak oleh sesiapa sahaja dengan kod QR.',
            },
        },
        {
            id: 'fixtures-teams-and-history',
            date: 'Dec 2026',
            setPiece: 'phase',
            status: 'current',
            title: {
                en: 'Fixtures and player history',
                ms: 'Jadual dan sejarah pemain',
            },
            text: {
                en: "Team fixtures, matches by venue, national teams and each player's past matches.",
                ms: 'Jadual pasukan, perlawanan mengikut venue, pasukan kebangsaan dan perlawanan lepas setiap pemain.',
            },
        },
        {
            id: 'privacy-notice-and-terms',
            date: 'Early 2027',
            setPiece: 'lineout',
            status: 'next',
            title: {
                en: 'Privacy notice and terms',
                ms: 'Notis privasi dan terma',
            },
            text: {
                en: 'Written in English and Bahasa Melayu, now in final review.',
                ms: 'Ditulis dalam Bahasa Inggeris dan Bahasa Melayu, kini dalam semakan akhir.',
            },
        },
        {
            id: 'one-home-for-rugby',
            date: '2027',
            setPiece: 'try',
            status: 'next',
            title: {
                en: 'One home for rugby in Malaysia',
                ms: 'Satu pusat ragbi di Malaysia',
            },
            text: {
                en: 'Fans follow every competition, and organisers keep their tournament data in one place.',
                ms: 'Peminat mengikuti setiap pertandingan, dan penganjur mengurus data kejohanan mereka di satu tempat.',
            },
        },
    ],
};

export const JOURNEYS: Journey[] = [JOURNEY_2, JOURNEY_1];

export const ROADMAP: Roadmap = {
    now: [
        {
            title: {
                en: 'Account emails (invites, password reset)',
                ms: 'E-mel akaun (jemputan, tetapan semula kata laluan)',
            },
            testing: true,
        },
    ],
    next: [
        {
            title: {
                en: 'Privacy notice and terms',
                ms: 'Notis privasi dan terma',
            },
        },
        {
            title: {
                en: 'More guided tours for organisers',
                ms: 'Lebih banyak panduan langkah demi langkah untuk penganjur',
            },
        },
    ],
    later: [
        {
            title: {
                en: 'Player accounts: claim your profile',
                ms: 'Akaun pemain: tuntut profil anda',
            },
        },
        {
            title: {
                en: 'Broadcast overlays and a shared match clock',
                ms: 'Tindanan siaran langsung dan jam perlawanan bersama',
            },
        },
        {
            title: {
                en: 'Mobile app (late 2027)',
                ms: 'Aplikasi mudah alih (hujung 2027)',
            },
        },
    ],
};
