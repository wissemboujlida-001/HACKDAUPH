module.exports = {
    content: {
        relative: true,
        files: ['./src/main/resources/templates/**/*.html', './src/main/resources/static/js/*.js'],
    },
    theme: {
        extend: {
            colors: {
                marque: {
                    50: '#EFFAFA', 100: '#D5F1F2', 200: '#A9E1E4', 300: '#6FC9CF', 400: '#34A9B2',
                    500: '#16919C', 600: '#0E7C87', 700: '#0B6570', 800: '#0B5560', 900: '#0A434C',
                },
            },
        },
    },
};
