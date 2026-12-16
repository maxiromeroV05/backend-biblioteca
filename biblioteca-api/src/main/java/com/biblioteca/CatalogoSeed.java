package com.biblioteca;

import com.biblioteca.entity.Autor;
import com.biblioteca.entity.Categoria;
import com.biblioteca.entity.Libro;
import com.biblioteca.repository.AutorRepository;
import com.biblioteca.repository.CategoriaRepository;
import com.biblioteca.repository.LibroRepository;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

/**
 * Catálogo de ejemplo para el entorno local (H2 en memoria).
 * No se activa con el perfil "cloud" para no interferir con la base real.
 */
@Configuration
@Profile("!cloud")
public class CatalogoSeed {

    @Bean
    CommandLineRunner sembrarCatalogo(
            AutorRepository autores,
            CategoriaRepository categorias,
            LibroRepository libros) {
        return args -> {
            // ISBN-13 de ediciones conocidas: el front los usa para buscar la portada
            // en Open Library (si no existe, dibuja una portada propia).
            Categoria novela = categoria(categorias, "Novela", "Obras de ficción narrativa");
            Categoria cuento = categoria(categorias, "Cuento", "Relatos y colecciones de cuentos");
            Categoria poesia = categoria(categorias, "Poesía", "Obras en verso");
            Categoria historia = categoria(categorias, "Historia", "Divulgación histórica");
            Categoria ciencia = categoria(categorias, "Ciencia", "Divulgación científica");
            Categoria tecnologia = categoria(categorias, "Tecnología", "Libros técnicos y de desarrollo");

            Autor saintExupery = autor(autores, "Antoine de", "Saint-Exupéry", "Francesa");
            Autor garciaMarquez = autor(autores, "Gabriel García", "Márquez", "Colombiana");
            Autor allende = autor(autores, "Isabel", "Allende", "Chilena");
            Autor bolano = autor(autores, "Roberto", "Bolaño", "Chilena");
            Autor neruda = autor(autores, "Pablo", "Neruda", "Chilena");
            Autor cervantes = autor(autores, "Miguel de", "Cervantes", "Española");
            Autor rulfo = autor(autores, "Juan", "Rulfo", "Mexicana");
            Autor borges = autor(autores, "Jorge Luis", "Borges", "Argentina");
            Autor orwell = autor(autores, "George", "Orwell", "Británica");
            Autor harari = autor(autores, "Yuval Noah", "Harari", "Israelí");
            Autor diamond = autor(autores, "Jared", "Diamond", "Estadounidense");
            Autor hawking = autor(autores, "Stephen", "Hawking", "Británica");
            Autor martin = autor(autores, "Robert C.", "Martin", "Estadounidense");
            Autor fowler = autor(autores, "Martin", "Fowler", "Británica");
            Autor hunt = autor(autores, "Andrew", "Hunt", "Estadounidense");

            libro(libros, "El principito", "9780156012195", "Harcourt", 1943, 4, saintExupery, novela);
            libro(libros, "Cien años de soledad", "9780307474728", "Vintage Español", 1967, 3, garciaMarquez, novela);
            libro(libros, "La casa de los espíritus", "9780553383805", "Bantam", 1982, 3, allende, novela);
            libro(libros, "Los detectives salvajes", "9780312427481", "Picador", 1998, 2, bolano, novela);
            libro(libros, "Don Quijote de la Mancha", "9780060934347", "Ecco", 1605, 2, cervantes, novela);
            libro(libros, "Pedro Páramo", "9780802133908", "Grove Press", 1955, 2, rulfo, novela);
            libro(libros, "1984", "9780451524935", "Signet Classics", 1949, 4, orwell, novela);
            libro(libros, "Ficciones", "9780802130303", "Grove Press", 1944, 2, borges, cuento);
            libro(libros, "Veinte poemas de amor y una canción desesperada", "9780142437704", "Penguin Classics", 1924, 3, neruda, poesia);
            libro(libros, "Sapiens: De animales a dioses", "9780062316097", "Harper", 2014, 5, harari, historia);
            libro(libros, "Armas, gérmenes y acero", "9780393317558", "W. W. Norton", 1997, 2, diamond, historia);
            libro(libros, "Breve historia del tiempo", "9780553380163", "Bantam", 1988, 3, hawking, ciencia);
            libro(libros, "Clean Code", "9780132350884", "Prentice Hall", 2008, 2, martin, tecnologia);
            libro(libros, "Refactoring", "9780134757599", "Addison-Wesley", 2018, 2, fowler, tecnologia);
            libro(libros, "The Pragmatic Programmer", "9780201616224", "Addison-Wesley", 1999, 2, hunt, tecnologia);
        };
    }

    private Categoria categoria(CategoriaRepository repo, String nombre, String descripcion) {
        return repo.findByNombreIgnoreCase(nombre).orElseGet(() -> {
            Categoria categoria = new Categoria();
            categoria.setNombre(nombre);
            categoria.setDescripcion(descripcion);
            return repo.save(categoria);
        });
    }

    private Autor autor(AutorRepository repo, String nombre, String apellido, String nacionalidad) {
        return repo.findByNombreContainingIgnoreCaseOrApellidoContainingIgnoreCase(nombre, apellido)
                .stream()
                .findFirst()
                .orElseGet(() -> {
                    Autor autor = new Autor();
                    autor.setNombre(nombre);
                    autor.setApellido(apellido);
                    autor.setNacionalidad(nacionalidad);
                    return repo.save(autor);
                });
    }

    private void libro(LibroRepository repo, String titulo, String isbn, String editorial,
                       Integer anio, Integer cantidad, Autor autor, Categoria categoria) {
        if (repo.findByIsbn(isbn).isPresent()) {
            return;
        }

        Libro libro = new Libro();
        libro.setTitulo(titulo);
        libro.setIsbn(isbn);
        libro.setEditorial(editorial);
        libro.setAnioPublicacion(anio);
        libro.setCantidadTotal(cantidad);
        libro.setCantidadDisponible(cantidad);
        libro.setAutor(autor);
        libro.setCategoria(categoria);
        repo.save(libro);
    }
}
